package com.hua.mygov.govapp.core.service.features.request;

import com.hua.mygov.govapp.core.events.BusinessEvent;
import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.repository.*;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.ForbiddenException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.features.catalog.CatalogService;
import com.hua.mygov.govapp.core.service.features.common.ActorLoader;
import com.hua.mygov.govapp.core.service.features.common.FileStorageService;
import com.hua.mygov.govapp.core.service.features.request.helpers.ApplicationDocuments;
import com.hua.mygov.govapp.core.service.features.request.helpers.ApplicationRules;
import com.hua.mygov.govapp.core.service.features.request.helpers.PayloadHashes;
import com.hua.mygov.govapp.core.service.model.FileUpload;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.Decision;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.SubmitApplicationCommand;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static com.hua.mygov.govapp.core.service.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests των RequestService, RequestSubmissionService και StaffRequestService με mocks (χωρίς βάση).
 * Οι συναλλαγές ελέγχονται εδώ ως σειρά κλήσεων·
 * το πραγματικό rollback (T08, T17) θέλει integration test με PostgreSQL.
 */
class RequestServiceTest {

    private static final byte[] PDF = "%PDF-1.4 test".getBytes(StandardCharsets.US_ASCII);

    @TempDir
    Path tempDir;

    ApplicationRepository applications = mock(ApplicationRepository.class);
    DocumentRepository documents = mock(DocumentRepository.class);
    CommentRepository comments = mock(CommentRepository.class);
    StatusHistoryRepository history = mock(StatusHistoryRepository.class);
    UserRepository users = mock(UserRepository.class);
    CatalogService catalog = mock(CatalogService.class);
    ProtocolNumberGenerator protocols = mock(ProtocolNumberGenerator.class);
    PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    /** Τα επιχειρηματικά γεγονότα (BusinessEvent) που δημοσιεύτηκαν. */
    List<Object> publishedEvents = new ArrayList<>();
    Clock clock = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneId.of("Europe/Athens"));

    FileStorageService storage;
    RequestService service;
    RequestSubmissionService submissionService;
    StaffRequestService staffService;

    Department dep1 = department(1);
    Department dep2 = department(2);
    User citizen = user(10, Role.CITIZEN, null);
    User otherCitizen = user(11, Role.CITIZEN, null);
    User employee = user(20, Role.EMPLOYEE, dep1);
    User employeeOtherDep = user(21, Role.EMPLOYEE, dep2);
    ApplicationType type = type(100, dep1);

    @BeforeEach
    void setUp() {
        storage = new FileStorageService(tempDir.toString());
        ActorLoader actors = new ActorLoader(users);
        StatusHistoryRecorder historyRecorder = new StatusHistoryRecorder(history, publishedEvents::add);
        RequestDocumentValidator documentValidator = new RequestDocumentValidator(catalog, storage);
        service = new RequestService(applications, documents, comments, history, actors, storage, clock,
                publishedEvents::add);
        submissionService = new RequestSubmissionService(applications, documents, actors, catalog, protocols, storage,
                documentValidator, historyRecorder, txManager, clock);
        staffService = new StaffRequestService(applications, documents, comments, history, users, actors,
                historyRecorder, clock);
        for (User u : List.of(citizen, otherCitizen, employee, employeeOtherDep)) {
            when(users.findById(u.getId())).thenReturn(Optional.of(u));
        }
        when(catalog.getActiveType(type.getId())).thenReturn(type);
        when(catalog.getRequirements(type.getId())).thenReturn(List.of(requirement("Ταυτότητα", true)));
        when(applications.saveAndFlush(any())).thenAnswer(inv -> withId(inv.getArgument(0, Application.class), 500));
    }

    // ------------------------------------------------------------------ UC-04

    @Test
    void submit_valid_createsPendingWithProtocolAndHistory() {
        when(protocols.next()).thenReturn("MCG-2026-000001");

        Application app = submissionService.submit(citizen.getId(), command(List.of(pdf("Ταυτότητα")), null));

        assertThat(app.getStatus()).isEqualTo(Applicationstatus.PENDING);
        assertThat(app.getProtocolnumber()).isEqualTo("MCG-2026-000001");
        verify(documents).save(any(Document.class));
        verify(history).save(any(StatusHistory.class));
        assertThat(filesIn("applications")).hasSize(1); // το αρχείο μετακινήθηκε μετά το commit
        assertThat(filesIn("tmp")).isEmpty();
    }

    @Test
    void submit_missingMandatoryDocument_is400_andNothingIsWritten() { // T07
        assertThatThrownBy(() -> submissionService.submit(citizen.getId(), command(List.of(), null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Ταυτότητα");
        verify(applications, never()).saveAndFlush(any());
        verifyNoInteractions(protocols);
    }

    @Test
    void submit_fakePdf_isRejected() {
        FileUpload fake = new FileUpload("x.pdf", "application/pdf", "not a pdf".getBytes().length, "not a pdf".getBytes(), "Ταυτότητα");
        assertThatThrownBy(() -> submissionService.submit(citizen.getId(), command(List.of(fake), null)))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void submit_whenMitosDown_stillSucceeds_withoutCallingMitos() { // T22
        // Τα δικαιολογητικά είναι στη βάση· η υποβολή δεν εξαρτάται από το MITOS.
        when(catalog.requireProcedure(any())).thenThrow(new RemoteUnavailableException("down", null));
        when(protocols.next()).thenReturn("MCG-2026-000009");

        Application app = submissionService.submit(citizen.getId(), command(List.of(pdf("Ταυτότητα")), null));

        assertThat(app.getStatus()).isEqualTo(Applicationstatus.PENDING);
        verify(catalog, never()).requireProcedure(any());
    }

    @Test
    void submit_protocolCollision_retriesInNewTransactionWithNewNumber() { // BR-01
        when(protocols.next()).thenReturn("MCG-2026-000001", "MCG-2026-000002");
        doThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint \""
                + Application.UQ_PROTOCOL + "\""))
                .doAnswer(inv -> withId(inv.getArgument(0, Application.class), 501))
                .when(applications).saveAndFlush(any());

        Application app = submissionService.submit(citizen.getId(), command(List.of(pdf("Ταυτότητα")), null));

        assertThat(app.getProtocolnumber()).isEqualTo("MCG-2026-000002");
        verify(txManager, times(1)).rollback(any());
        verify(txManager, times(1)).commit(any());
    }

    @Test
    void submit_failureInsideTransaction_rollsBackAndDeletesTempFiles() { // T08 (σε επίπεδο service)
        when(protocols.next()).thenReturn("MCG-2026-000003");
        when(history.save(any())).thenThrow(new IllegalStateException("forced failure"));

        assertThatThrownBy(() -> submissionService.submit(citizen.getId(), command(List.of(pdf("Ταυτότητα")), null)))
                .isInstanceOf(IllegalStateException.class);
        verify(txManager).rollback(any());
        verify(txManager, never()).commit(any());
        assertThat(filesIn("tmp")).isEmpty();
        assertThat(filesIn("applications")).isEmpty();
    }

    @Test
    void submit_sameIdempotencyKeySamePayload_returnsSameApplication() { // A2 / T24
        List<FileUpload> files = List.of(pdf("Ταυτότητα"));
        Application previous = application(42, citizen, type, Applicationstatus.PENDING);
        previous.setPayloadHash(PayloadHashes.hashPayload(type.getId(), "περιγραφή", files));
        when(applications.findByIdempotencyKey("key-1")).thenReturn(Optional.of(previous));

        Application app = submissionService.submit(citizen.getId(), command(files, "key-1"));

        assertThat(app).isSameAs(previous);
        verify(applications, never()).saveAndFlush(any());
    }

    @Test
    void submit_sameIdempotencyKeyDifferentPayload_is409() { // A2 / T24
        Application previous = application(42, citizen, type, Applicationstatus.PENDING);
        previous.setPayloadHash("other");
        when(applications.findByIdempotencyKey("key-1")).thenReturn(Optional.of(previous));

        assertThatThrownBy(() -> submissionService.submit(citizen.getId(), command(List.of(pdf("Ταυτότητα")), "key-1")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void submit_byEmployee_isForbidden() {
        assertThatThrownBy(() -> submissionService.submit(employee.getId(), command(List.of(), null)))
                .isInstanceOf(ForbiddenException.class);
    }

    // ------------------------------------------------------------------ UC-06

    @Test
    void getMyApplication_ofOtherCitizen_is404() { // BR-03 / T11
        when(applications.findByIdAndUserId(42L, otherCitizen.getId())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getMyApplication(otherCitizen.getId(), 42L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void currentDocuments_keepsNewestPerType() {
        Document a1 = withId(new Document(), 1);
        a1.setDocumentType("Ταυτότητα");
        Document b = withId(new Document(), 2);
        b.setDocumentType("Βεβαίωση");
        Document a2 = withId(new Document(), 3);
        a2.setDocumentType("Ταυτότητα");

        assertThat(ApplicationDocuments.currentDocuments(List.of(a1, b, a2))).containsExactly(a2, b);
    }

    // ------------------------------------------------------------------ UC-11

    @Test
    void decide_rejectWithoutReason_is400() { // BR-05 / T17
        Application app = application(42, citizen, type, Applicationstatus.PENDING);
        when(applications.findByIdForUpdate(42L)).thenReturn(Optional.of(app));

        assertThatThrownBy(() -> staffService.decide(employee.getId(), 42L, Decision.REJECT, "  "))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(app.getStatus()).isEqualTo(Applicationstatus.PENDING);
        verify(history, never()).save(any());
        assertThat(publishedEvents).isEmpty();   // καμία αλλαγή, κανένα γεγονός
    }

    @Test
    void decide_alreadyDecided_is409() { // BR-02 / T17
        Application app = application(42, citizen, type, Applicationstatus.APPROVED);
        when(applications.findByIdForUpdate(42L)).thenReturn(Optional.of(app));

        assertThatThrownBy(() -> staffService.decide(employee.getId(), 42L, Decision.REJECT, "λόγος"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void decide_employeeOfOtherDepartment_is403() { // T15
        Application app = application(42, citizen, type, Applicationstatus.PENDING);
        when(applications.findByIdForUpdate(42L)).thenReturn(Optional.of(app));

        assertThatThrownBy(() -> staffService.decide(employeeOtherDep.getId(), 42L, Decision.APPROVE, null))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void decide_approve_setsStatusAndWritesHistory() {
        Application app = application(42, citizen, type, Applicationstatus.PENDING);
        when(applications.findByIdForUpdate(42L)).thenReturn(Optional.of(app));

        staffService.decide(employee.getId(), 42L, Decision.APPROVE, null);

        assertThat(app.getStatus()).isEqualTo(Applicationstatus.APPROVED);
        assertThat(app.getDecidedAt()).isEqualTo(clock.instant());
        verify(history).save(any(StatusHistory.class));
        // το γεγονός φέρει το τμήμα του τύπου αιτήματος, τη μετάβαση και την κατάσταση μετά την αλλαγή
        assertThat(publishedEvents).singleElement().isInstanceOfSatisfying(BusinessEvent.class, e -> {
            assertThat(e.schemaVersion()).isEqualTo(BusinessEvent.SCHEMA_VERSION);
            assertThat(e.type()).isEqualTo(BusinessEvent.APPLICATION_STATUS_CHANGED);
            assertThat(e.eventId()).isNotBlank();
            assertThat(e.correlationId()).isNotBlank();
            assertThat(e.key()).isEqualTo(dep1.getId().toString());
            assertThat(e.entityId()).isEqualTo(42L);
            assertThat(e.fromStatus()).isEqualTo("PENDING");
            assertThat(e.toStatus()).isEqualTo("APPROVED");
            assertThat(e.decidedAt()).isEqualTo(clock.instant());
            assertThat(e.occurredAt()).isEqualTo(clock.instant());
        });
    }

    @Test
    void transitionTable_onlyFromPending() {
        assertThat(ApplicationRules.isAllowedTransition(Applicationstatus.PENDING, Applicationstatus.APPROVED))
                .isTrue();
        assertThat(ApplicationRules.isAllowedTransition(Applicationstatus.PENDING, Applicationstatus.REJECTED))
                .isTrue();
        assertThat(ApplicationRules.isAllowedTransition(Applicationstatus.APPROVED, Applicationstatus.REJECTED))
                .isFalse();
        assertThat(ApplicationRules.isAllowedTransition(Applicationstatus.REJECTED, Applicationstatus.PENDING))
                .isFalse();
    }

    // ------------------------------------------------------------------ UC-09

    @Test
    void assign_twiceToSameEmployee_is409() { // T16
        Application app = application(42, citizen, type, Applicationstatus.PENDING);
        app.setAssignedEmployee(employee);
        when(applications.findByIdForUpdate(42L)).thenReturn(Optional.of(app));

        assertThatThrownBy(() -> staffService.assign(employee.getId(), 42L, employee.getId()))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void assign_toEmployeeOfOtherDepartment_is409() {
        Application app = application(42, citizen, type, Applicationstatus.PENDING);
        when(applications.findByIdForUpdate(42L)).thenReturn(Optional.of(app));

        assertThatThrownBy(() -> staffService.assign(employee.getId(), 42L, employeeOtherDep.getId()))
                .isInstanceOf(ConflictException.class);
    }

    // ------------------------------------------------------------------ UC-17

    @Test
    void markOverdue_onlyPendingPastDeadline() { // T21
        Application late = application(1, citizen, type, Applicationstatus.PENDING);
        late.setSubmittedAt(Instant.parse("2026-11-20T10:00:00Z")); // 17 ημέρες, προθεσμία 10
        Application recent = application(2, citizen, type, Applicationstatus.PENDING);
        recent.setSubmittedAt(Instant.parse("2026-12-05T10:00:00Z"));
        when(applications.findByStatusAndOverdueFalse(Applicationstatus.PENDING)).thenReturn(List.of(late, recent));
        when(applications.markOverdue(List.of(1L))).thenReturn(1);

        assertThat(service.markOverdueApplications()).isEqualTo(1);
        // μόνο το εκπρόθεσμο πηγαίνει στο bulk UPDATE· τα entities δεν αλλάζουν (όχι dirty checking, Π2)
        verify(applications).markOverdue(List.of(1L));
        assertThat(late.isOverdue()).isFalse();
        // ένα γεγονός ανά εκπρόθεσμο αίτημα, με το τμήμα του
        assertThat(publishedEvents).singleElement().isInstanceOfSatisfying(BusinessEvent.class, e -> {
            assertThat(e.type()).isEqualTo(BusinessEvent.APPLICATION_OVERDUE);
            assertThat(e.entityId()).isEqualTo(1L);
            assertThat(e.departmentId()).isEqualTo(dep1.getId());
            assertThat(e.overdue()).isTrue();
        });
    }

    @Test
    void markOverdue_nothingExpired_noUpdate() {
        Application recent = application(2, citizen, type, Applicationstatus.PENDING);
        recent.setSubmittedAt(Instant.parse("2026-12-05T10:00:00Z"));
        when(applications.findByStatusAndOverdueFalse(Applicationstatus.PENDING)).thenReturn(List.of(recent));

        assertThat(service.markOverdueApplications()).isZero();
        verify(applications, never()).markOverdue(any());
        assertThat(publishedEvents).isEmpty();
    }

    // ------------------------------------------------------------------ βοηθητικά

    private SubmitApplicationCommand command(List<FileUpload> files, String key) {
        return new SubmitApplicationCommand(type.getId(), "περιγραφή", files, key);
    }

    private static FileUpload pdf(String documentType) {
        return new FileUpload("doc.pdf", "application/pdf", PDF.length, PDF, documentType);
    }

    private DocumentRequirement requirement(String name, boolean mandatory) {
        DocumentRequirement r = new DocumentRequirement();
        r.setApplicationType(type);
        r.setName(name);
        r.setMandatory(mandatory);
        return r;
    }

    private List<Path> filesIn(String folder) {
        Path dir = tempDir.resolve(folder);
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> s = Files.list(dir)) {
            return s.toList();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
