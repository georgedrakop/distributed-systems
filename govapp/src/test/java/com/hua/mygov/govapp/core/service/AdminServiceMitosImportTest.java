package com.hua.mygov.govapp.core.service;

import com.hua.mygov.govapp.core.model.entity.ApplicationType;
import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.DocumentRequirement;
import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.repository.*;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.model.ServiceResults.MitosImportResult;
import com.hua.mygov.govapp.integration.dto.ProcedureDTO;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import static com.hua.mygov.govapp.core.service.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** UC-13: εισαγωγή δικαιολογητικών από το MITOS (GET → DocumentRequirement). */
class AdminServiceMitosImportTest {

    ApplicationTypeRepository types = mock(ApplicationTypeRepository.class);
    DocumentRequirementRepository requirements = mock(DocumentRequirementRepository.class);
    UserRepository users = mock(UserRepository.class);
    CatalogService catalog = mock(CatalogService.class);

    AdminService service;
    Department dep = department(1);
    User admin = user(1, Role.ADMIN, null);
    ApplicationType type = type(100, dep);

    @BeforeEach
    void setUp() {
        service = new AdminService(types, requirements, mock(DepartmentRepository.class),
                mock(ServiceScheduleRepository.class), mock(ApplicationRepository.class),
                mock(ProblemReportRepository.class), users, catalog, new ActorLoader(users),
                mock(PasswordEncoder.class), Clock.systemUTC());
        when(users.findById(admin.getId())).thenReturn(Optional.of(admin));
        when(types.findById(type.getId())).thenReturn(Optional.of(type));
        type.setMitosId("451238");
    }

    @Test
    @SuppressWarnings("unchecked")
    void import_addsEvidencesAsMandatoryRequirements_andSkipsExisting() {
        DocumentRequirement existing = new DocumentRequirement();
        existing.setName("Αντίγραφο ταυτότητας");
        when(requirements.findByApplicationTypeIdOrderByNameAsc(type.getId())).thenReturn(List.of(existing));
        when(catalog.requireProcedure(type)).thenReturn(procedure(List.of(
                new ProcedureDTO.Evidence("Δικαιολογητικό", "Αντίγραφο ταυτότητας"),
                new ProcedureDTO.Evidence("Δικαιολογητικό", "Λογαριασμός ΔΕΚΟ"))));

        MitosImportResult result = service.importRequirementsFromMitos(admin.getId(), type.getId());

        assertThat(result.added()).isEqualTo(1);
        assertThat(result.skipped()).isEqualTo(1);
        ArgumentCaptor<List<DocumentRequirement>> saved = ArgumentCaptor.forClass(List.class);
        verify(requirements).saveAll(saved.capture());
        assertThat(saved.getValue()).singleElement().satisfies(r -> {
            assertThat(r.getName()).isEqualTo("Λογαριασμός ΔΕΚΟ");
            assertThat(r.isMandatory()).isTrue();
        });
    }

    @Test
    void import_withoutMitosCode_is400() {
        type.setMitosId(null);
        assertThatThrownBy(() -> service.importRequirementsFromMitos(admin.getId(), type.getId()))
                .isInstanceOf(BusinessRuleException.class);
        verifyNoInteractions(catalog);
    }

    @Test
    void import_whenMitosDown_writesNothing() {
        when(catalog.requireProcedure(type)).thenThrow(new RemoteUnavailableException("down", null));
        assertThatThrownBy(() -> service.importRequirementsFromMitos(admin.getId(), type.getId()))
                .isInstanceOf(RemoteUnavailableException.class);
        verify(requirements, never()).saveAll(any());
    }

    @Test
    void shorten_cutsAtWordBoundary() {
        String longText = "Υπεύθυνη δήλωση ".repeat(20);
        String shortName = AdminService.shorten(longText, 40);
        assertThat(shortName).hasSizeLessThanOrEqualTo(40).endsWith("…");
        assertThat(AdminService.shorten("  Λογαριασμός   ΔΕΚΟ ", 40)).isEqualTo("Λογαριασμός ΔΕΚΟ");
    }

    private static ProcedureDTO procedure(List<ProcedureDTO.Evidence> evidences) {
        return new ProcedureDTO("451238", "uuid", "Βεβαίωση μόνιμης κατοικίας", null, null, null, null, evidences);
    }
}
