package com.hua.mygov.govapp.it;

import com.hua.mygov.govapp.core.model.entity.Application;
import com.hua.mygov.govapp.core.model.entity.ApplicationType;
import com.hua.mygov.govapp.core.model.entity.Appointment;
import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Appointmentstatus;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.ApplicationRepository;
import com.hua.mygov.govapp.core.model.repository.ApplicationTypeRepository;
import com.hua.mygov.govapp.core.model.repository.AppointmentRepository;
import com.hua.mygov.govapp.core.model.repository.DepartmentRepository;
import com.hua.mygov.govapp.core.model.repository.DocumentRepository;
import com.hua.mygov.govapp.core.model.repository.StatusHistoryRepository;
import com.hua.mygov.govapp.core.model.repository.UserRepository;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.features.appointment.AppointmentService;
import com.hua.mygov.govapp.core.service.features.request.RequestSubmissionService;
import com.hua.mygov.govapp.core.service.features.request.StaffRequestService;
import com.hua.mygov.govapp.core.service.model.FileUpload;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.BookAppointmentCommand;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.Decision;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.SubmitApplicationCommand;
import com.hua.mygov.govapp.integration.ports.EmailVerificationPort;
import com.hua.mygov.govapp.integration.ports.ProcedureReceiverPort;
import com.hua.mygov.govapp.integration.ports.emailSentPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Έλεγχοι ταυτοχρονισμού και ακεραιότητας με ΠΡΑΓΜΑΤΙΚΗ PostgreSQL (Testcontainers): sequence πρωτοκόλλου,
 * UNIQUE του idempotency key, exclusion constraint των ραντεβού και lock_timeout. Με mocks αυτά δεν ελέγχονται.
 * <p>
 * Χρειάζεται Docker. Χωρίς Docker τα tests παραλείπονται (disabledWithoutDocker), ώστε το {@code mvnw test} να
 * περνά και χωρίς αυτό. Οι εξωτερικές υπηρεσίες (AbstractAPI, Gmail, MITOS) είναι mocks.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        // Η σύνδεση έρχεται από το container (@ServiceConnection)· τα DB_* υπάρχουν μόνο για τα placeholders
        "DB_HOST=unused", "DB_PORT=5432", "DB_NAME=unused", "DB_USERNAME=unused", "DB_PASSWORD=unused",
        "JWT_SECRET=integration-test-secret-not-for-production-0123456789",
        "GOOGLE_CLIENT_ID=test", "GOOGLE_CLIENT_SECRET=test", "GOOGLE_REFRESH_TOKEN=test",
        "ABSTRACT_EMAIL_API_KEY=test",
        "app.overdue.cron=-",                        // ο scheduler δεν τρέχει μόνος του στα tests
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "FILE_STORAGE_DIR=${java.io.tmpdir}/govapp-it"
})
class ConcurrencyIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @MockitoBean EmailVerificationPort emailVerifier;
    @MockitoBean emailSentPort emailSender;
    @MockitoBean ProcedureReceiverPort mitos;

    @Autowired RequestSubmissionService requestSubmissionService;
    @Autowired StaffRequestService staffRequestService;
    @Autowired AppointmentService appointmentService;
    @Autowired ApplicationRepository applications;
    @Autowired ApplicationTypeRepository types;
    @Autowired AppointmentRepository appointments;
    @Autowired DepartmentRepository departments;
    @Autowired DocumentRepository documents;
    @Autowired StatusHistoryRepository history;
    @Autowired UserRepository users;
    @Autowired PlatformTransactionManager transactionManager;

    static final byte[] PDF = "%PDF-1.4\n% test\n".getBytes(StandardCharsets.US_ASCII);

    Department department;
    ApplicationType type;
    User citizen;
    User employee;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        // Τμήμα από το DepartmentFixture (έχει ωράριο Δευτέρα-Παρασκευή 09:00-13:00 ανά 30')
        department = departments.findByName("Δημοτολόγιο").orElseThrow();
        type = new ApplicationType();
        type.setName("IT τύπος " + suffix);
        type.setDepartment(department);
        type.setDeadlineDays(10);
        type.setActive(true);
        type = types.save(type);                     // χωρίς υποχρεωτικά δικαιολογητικά
        citizen = user("citizen" + suffix, Role.CITIZEN, null);
        employee = user("employee" + suffix, Role.EMPLOYEE, department);
    }

    /** Θέμα 6: «αποτροπή διπλής καταχώρισης πρωτοκόλλου υπό ανταγωνισμό». */
    @Test
    void protocolNumbers_areUnique_underConcurrentSubmissions() throws Exception {
        int n = 12;
        List<Callable<Application>> calls = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            calls.add(() -> requestSubmissionService.submit(citizen.getId(),
                    new SubmitApplicationCommand(type.getId(), "ταυτόχρονη υποβολή", List.of(), UUID.randomUUID().toString())));
        }
        List<Application> created = runTogether(calls);

        assertThat(created).hasSize(n);
        assertThat(created.stream().map(Application::getProtocolnumber).distinct()).hasSize(n);
    }

    /** A2 + Atomicity: ίδιο key ταυτόχρονα -> ένα αίτημα· η συναλλαγή του δεύτερου γίνεται ολόκληρη rollback. */
    @Test
    void sameIdempotencyKey_concurrently_oneApplication_loserRolledBackCompletely() throws Exception {
        String key = UUID.randomUUID().toString();
        Callable<Application> submit = () -> requestSubmissionService.submit(
                citizen.getId(), new SubmitApplicationCommand(
                type.getId(), "διπλό κλικ", List.of(new FileUpload("doc.pdf", "application/pdf", PDF.length, PDF, "Έγγραφο")), key));

        List<Callable<Application>> twice = List.of(submit, submit);
        List<Application> results = runTogether(twice);

        assertThat(results).extracting(Application::getId).containsOnly(results.get(0).getId());
        Application app = applications.findByIdempotencyKey(key).orElseThrow();
        // ούτε έγγραφα ούτε ιστορικό από τη συναλλαγή που έχασε (όλα ή τίποτα)
        assertThat(documents.findByApplicationId(app.getId())).hasSize(1);
        assertThat(history.findByApplicationIdOrderByChangedAtAsc(app.getId())).hasSize(1);
    }

    /** UC-07 / TX-3: δύο πολίτες στο τελευταίο slot -> μία κράτηση, ένα 409 (exclusion constraint). */
    @Test
    void lastSlot_twoCitizens_onlyOneBooks() throws Exception {
        User other = user("citizen2-" + UUID.randomUUID().toString().substring(0, 8), Role.CITIZEN, null);
        LocalDate tuesday = LocalDate.now().plusWeeks(1).with(TemporalAdjusters.nextOrSame(DayOfWeek.TUESDAY));
        LocalTime slot = LocalTime.of(12, 30);
        BookAppointmentCommand cmd = new BookAppointmentCommand(department.getId(), tuesday, slot, null);

        List<Callable<String>> bookings = List.of(
                () -> book(citizen.getId(), cmd),
                () -> book(other.getId(), cmd));
        List<String> outcomes = runTogether(bookings);

        assertThat(outcomes).containsExactlyInAnyOrder("OK", "409");
        long scheduled = appointments.findAll().stream()
                .filter(a -> a.getDate().equals(tuesday) && a.getStartTime().equals(slot)
                        && a.getStatus() == Appointmentstatus.SCHEDULED
                        && a.getDepartment().getId().equals(department.getId()))
                .count();
        assertThat(scheduled).isEqualTo(1);
    }

    /** Π9: αν άλλη συναλλαγή κρατά το αίτημα, η απόφαση αποτυγχάνει σε ~3 s (lock_timeout) αντί να κολλήσει. */
    @Test
    void decision_whileRowLocked_failsFastWithLockTimeout() throws Exception {
        Application app = requestSubmissionService.submit(citizen.getId(),
                new SubmitApplicationCommand(type.getId(), "κλειδωμένο", List.of(), UUID.randomUUID().toString()));
        CountDownLatch locked = new CountDownLatch(1);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        Future<?> holder = pool.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(s -> {
            applications.findByIdForUpdate(app.getId()).orElseThrow();
            locked.countDown();
            sleep(6_000);                            // κρατά το lock περισσότερο από το lock_timeout
        }));
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

        long start = System.nanoTime();
        assertThatThrownBy(() -> staffRequestService.decide(employee.getId(), app.getId(), Decision.APPROVE, "εντάξει"))
                .isInstanceOf(PessimisticLockingFailureException.class);
        long waitedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

        assertThat(waitedMs).isLessThan(5_500);      // lock_timeout = 3 s, όχι αναμονή μέχρι να τελειώσει ο άλλος
        holder.get(15, TimeUnit.SECONDS);
        pool.shutdown();
    }

    // ------------------------------------------------------------------ βοηθητικά

    private String book(Long citizenId, BookAppointmentCommand cmd) {
        try {
            Appointment a = appointmentService.book(citizenId, cmd);
            return a.getId() != null ? "OK" : "?";
        } catch (ConflictException e) {
            return "409";
        }
    }

    /** Ξεκινά όλες τις κλήσεις ταυτόχρονα (CountDownLatch) και επιστρέφει τα αποτελέσματα. */
    private static <T> List<T> runTogether(List<Callable<T>> calls) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(calls.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        for (Callable<T> call : calls) {
            futures.add(pool.submit(() -> {
                start.await();
                return call.call();
            }));
        }
        start.countDown();
        List<T> results = new ArrayList<>();
        for (Future<T> f : futures) {
            results.add(f.get(60, TimeUnit.SECONDS));
        }
        pool.shutdown();
        return results;
    }

    private User user(String username, Role role, Department dep) {
        User u = new User();
        u.setUsername(username);
        u.setEmail(username + "@example.com");
        u.setPassword("{noop}not-used");
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        u.setDepartment(dep);
        u.setCreatedAt(Instant.now());
        return users.save(u);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
