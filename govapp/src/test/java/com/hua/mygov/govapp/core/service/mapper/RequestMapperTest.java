package com.hua.mygov.govapp.core.service.mapper;

import com.hua.mygov.govapp.core.model.entity.Application;
import com.hua.mygov.govapp.core.model.entity.ApplicationType;
import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.service.dto.RequestDetailsView;
import com.hua.mygov.govapp.core.service.dto.RequestView;
import com.hua.mygov.govapp.core.service.model.ServiceResults.CitizenApplicationView;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** DTO του REST API: σωστά πεδία, χωρίς idempotency key και hash (δεν τρέχει σε Docker). */
class RequestMapperTest {

    RequestMapper mapper = new RequestMapper();

    @Test
    void application_isMappedWithoutInternalFields() {
        Application app = application();

        RequestView view = mapper.convertApplicationToRequestView(app);

        assertThat(view.id()).isEqualTo(42L);
        assertThat(view.protocolNumber()).isEqualTo("2026/000042");
        assertThat(view.applicationTypeName()).isEqualTo("Πιστοποιητικό");
        assertThat(view.departmentName()).isEqualTo("Δημοτολόγιο");
        assertThat(view.status()).isEqualTo(Applicationstatus.PENDING);
        assertThat(view.description()).isEqualTo("για τράπεζα");
        assertThat(view.toString()).doesNotContain("secret-key").doesNotContain("hash-value");
    }

    @Test
    void citizenView_withoutDocumentsOrHistory_givesEmptyLists() {
        RequestDetailsView details = mapper.convertCitizenViewToRequestDetailsView(
                new CitizenApplicationView(application(), List.of(), List.of(), List.of(), List.of()));

        assertThat(details.request().id()).isEqualTo(42L);
        assertThat(details.currentDocuments()).isEmpty();
        assertThat(details.history()).isEmpty();
    }

    @Test
    void null_isMappedToNull() {
        assertThat(mapper.convertApplicationToRequestView(null)).isNull();
        assertThat(mapper.convertCitizenViewToRequestDetailsView(null)).isNull();
    }

    private static Application application() {
        Department department = new Department();
        department.setName("Δημοτολόγιο");
        ApplicationType type = new ApplicationType();
        type.setName("Πιστοποιητικό");
        type.setDepartment(department);
        Application app = new Application();
        ReflectionTestUtils.setField(app, "id", 42L);
        app.setProtocolnumber("2026/000042");
        app.setApplicationtype(type);
        app.setStatus(Applicationstatus.PENDING);
        app.setDescription("για τράπεζα");
        app.setSubmittedAt(Instant.parse("2026-12-10T09:15:00Z"));
        app.setIdempotencyKey("secret-key");
        app.setPayloadHash("hash-value");
        return app;
    }
}
