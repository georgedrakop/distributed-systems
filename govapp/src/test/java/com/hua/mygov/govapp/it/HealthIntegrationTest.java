package com.hua.mygov.govapp.it;

import com.hua.mygov.govapp.integration.ports.EmailVerificationPort;
import com.hua.mygov.govapp.integration.ports.ProcedureReceiverPort;
import com.hua.mygov.govapp.integration.ports.emailSentPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Β9β: health endpoint με τεκμηριωμένο scope, liveness ≠ readiness.
 * <ul>
 *   <li>liveness: μόνο η κατάσταση της διεργασίας· δεν εξαρτάται από τη βάση.</li>
 *   <li>readiness: η διεργασία δέχεται κίνηση ΚΑΙ η PostgreSQL απαντά. Οι εξωτερικές υπηρεσίες δεν μετέχουν.</li>
 * </ul>
 * Το τελευταίο test δείχνει τη διαφορά: όταν η εφαρμογή σταματά να δέχεται κίνηση, το readiness γίνεται 503 ενώ το
 * liveness μένει 200 (ο load balancer τη βγάζει εκτός, αλλά δεν χρειάζεται επανεκκίνηση).
 * <p>
 * Χρειάζεται Docker. Χωρίς Docker τα tests παραλείπονται (disabledWithoutDocker).
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "DB_HOST=unused", "DB_PORT=5432", "DB_NAME=unused", "DB_USERNAME=unused", "DB_PASSWORD=unused",
        "JWT_SECRET=integration-test-secret-not-for-production-0123456789",
        "GOOGLE_CLIENT_ID=test", "GOOGLE_CLIENT_SECRET=test", "GOOGLE_REFRESH_TOKEN=test",
        "ABSTRACT_EMAIL_API_KEY=test",
        "app.overdue.cron=-",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "FILE_STORAGE_DIR=${java.io.tmpdir}/govapp-it-health"
})
class HealthIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @MockitoBean EmailVerificationPort emailVerifier;
    @MockitoBean emailSentPort emailSender;
    @MockitoBean ProcedureReceiverPort mitos;

    @Autowired WebApplicationContext context;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void acceptTrafficAgain() {
        AvailabilityChangeEvent.publish(context, ReadinessState.ACCEPTING_TRAFFIC);
    }

    @Test
    void health_isPublic_andUp() throws Exception {
        mvc.perform(get("/actuator/health"))                       // χωρίς σύνδεση: όχι 401/302
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("UP")));
    }

    @Test
    void liveness_isUp_withoutDependencies() throws Exception {
        mvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("UP")))
                .andExpect(jsonPath("$.components").doesNotExist());  // δεν ελέγχει βάση ή άλλες εξαρτήσεις
    }

    @Test
    void readiness_includesDatabase_butNotExternalServices() throws Exception {
        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("UP")))
                .andExpect(jsonPath("$.components.readinessState.status", is("UP")))
                .andExpect(jsonPath("$.components.db.status", is("UP")))
                .andExpect(jsonPath("$.components.diskSpace").doesNotExist())
                .andExpect(jsonPath("$.components.mitos").doesNotExist());
    }

    @Test
    void refusingTraffic_readinessIs503_livenessStays200() throws Exception {
        AvailabilityChangeEvent.publish(context, ReadinessState.REFUSING_TRAFFIC);

        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status", is("OUT_OF_SERVICE")));
        mvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("UP")));
    }
}
