package com.hua.mygov.govapp.it;

import com.hua.mygov.govapp.core.model.entity.Application;
import com.hua.mygov.govapp.core.model.entity.ApplicationType;
import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.ApplicationRepository;
import com.hua.mygov.govapp.core.model.repository.ApplicationTypeRepository;
import com.hua.mygov.govapp.core.model.repository.DepartmentRepository;
import com.hua.mygov.govapp.core.model.repository.UserRepository;
import com.hua.mygov.govapp.core.security.JwtService;
import com.hua.mygov.govapp.integration.ports.EmailVerificationPort;
import com.hua.mygov.govapp.integration.ports.ProcedureReceiverPort;
import com.hua.mygov.govapp.integration.ports.emailSentPort;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration API (B11β): 401 χωρίς token, 403 με λάθος ρόλο, token για client, μόνο ενεργά δεδομένα,
 * σελιδοποίηση και 400 σε λάθος παραμέτρους. Πλήρης αλυσίδα: Spring Security + JWT + controllers + PostgreSQL.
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
        "FILE_STORAGE_DIR=${java.io.tmpdir}/govapp-it",
        // Ο client που δημιουργεί ο IntegrationClientProvisioner στην εκκίνηση (μόνο για το test)
        "INTEGRATION_CLIENT_ID=client01",
        "INTEGRATION_CLIENT_SECRET=" + IntegrationApiIntegrationTest.CLIENT_SECRET
})
class IntegrationApiIntegrationTest {

    static final String CLIENT_SECRET = "it-integration-secret-0123456789-abcdef";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @MockitoBean EmailVerificationPort emailVerifier;
    @MockitoBean emailSentPort emailSender;
    @MockitoBean ProcedureReceiverPort mitos;

    @Autowired WebApplicationContext context;
    @Autowired JwtService jwtService;
    @Autowired UserRepository users;
    @Autowired DepartmentRepository departments;
    @Autowired ApplicationTypeRepository types;
    @Autowired ApplicationRepository applications;

    MockMvc mvc;
    User activeCitizen;
    User pendingCitizen;
    Application pendingApplication;
    Application approvedApplication;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Department department = new Department();
        department.setName("IT τμήμα " + suffix);
        department = departments.save(department);
        ApplicationType type = new ApplicationType();
        type.setName("IT τύπος " + suffix);
        type.setDepartment(department);
        type.setDeadlineDays(10);
        type.setActive(true);
        type = types.save(type);

        activeCitizen = user("active" + suffix, UserStatus.ACTIVE);
        pendingCitizen = user("pending" + suffix, UserStatus.PENDING);   // email όχι επιβεβαιωμένο
        pendingApplication = application("IT-P-" + suffix, Applicationstatus.PENDING, type);
        approvedApplication = application("IT-A-" + suffix, Applicationstatus.APPROVED, type);
    }

    // ---------- 401 / 403 ----------

    @Test
    void withoutToken_is401_withApiError() throws Exception {
        mvc.perform(get("/api/v1/user/active"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status", is(401)))
                .andExpect(jsonPath("$.path", is("/api/v1/user/active")));
        mvc.perform(get("/api/v1/application/active"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidToken_is401() throws Exception {
        mvc.perform(get("/api/v1/user/active").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenWithoutIntegrationRole_is403() throws Exception {
        String citizenToken = jwtService.issue("user:" + activeCitizen.getId(), List.of("CITIZEN"));

        mvc.perform(get("/api/v1/user/active").header("Authorization", "Bearer " + citizenToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status", is(403)));
        mvc.perform(get("/api/v1/application/active").header("Authorization", "Bearer " + citizenToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void wrongClientSecret_is401() throws Exception {
        mvc.perform(post("/api/v1/auth/client-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":\"client01\",\"clientSecret\":\"wrong-secret-wrong-secret-wrong-123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status", is(401)));
    }

    @Test
    void missingClientSecret_is400() throws Exception {
        mvc.perform(post("/api/v1/auth/client-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":\"client01\"}"))
                .andExpect(status().isBadRequest());
    }

    // ---------- 200 ----------

    @Test
    void clientToken_isNotCached() throws Exception {
        mvc.perform(post("/api/v1/auth/client-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.tokenType", is("Bearer")));
    }

    @Test
    void activeUsers_onlyActive_withoutSensitiveFields() throws Exception {
        mvc.perform(get("/api/v1/user/active").param("size", "100").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].status", everyItem(is("ACTIVE"))))
                .andExpect(jsonPath("$.content[*].username", hasItem(activeCitizen.getUsername())))
                .andExpect(jsonPath("$.content[*].username", not(hasItem(pendingCitizen.getUsername()))))
                .andExpect(content().string(not(containsString("password"))))
                .andExpect(content().string(not(containsString("@example.com"))));
    }

    @Test
    void activeUsers_arePaged() throws Exception {
        String body = mvc.perform(get("/api/v1/user/active").param("page", "0").param("size", "1")
                        .header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page", is(0)))
                .andExpect(jsonPath("$.size", is(1)))
                .andExpect(jsonPath("$.content.length()", is(1)))
                .andReturn().getResponse().getContentAsString();

        int totalElements = ((Number) JsonPath.read(body, "$.totalElements")).intValue();
        int totalPages = ((Number) JsonPath.read(body, "$.totalPages")).intValue();
        org.assertj.core.api.Assertions.assertThat(totalElements).isGreaterThanOrEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(totalPages).isEqualTo(totalElements); // size=1
    }

    @Test
    void activeApplications_onlyPending() throws Exception {
        mvc.perform(get("/api/v1/application/active").param("size", "100").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].status", everyItem(is("PENDING"))))
                .andExpect(jsonPath("$.content[*].protocolNumber", hasItem(pendingApplication.getProtocolnumber())))
                .andExpect(jsonPath("$.content[*].protocolNumber", not(hasItem(approvedApplication.getProtocolnumber()))))
                .andExpect(content().string(not(containsString("προσωπικό κείμενο"))));
    }

    // ---------- 400 ----------

    @Test
    void invalidPaging_is400() throws Exception {
        mvc.perform(get("/api/v1/user/active").param("size", "1000").header("Authorization", bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)));
        mvc.perform(get("/api/v1/application/active").param("page", "-1").header("Authorization", bearer()))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/application/active").param("page", "abc").header("Authorization", bearer()))
                .andExpect(status().isBadRequest());
    }

    // ---------- helpers ----------

    private static String credentials() {
        return "{\"clientId\":\"client01\",\"clientSecret\":\"" + CLIENT_SECRET + "\"}";
    }

    /** Token από το ίδιο το endpoint, όπως θα το έπαιρνε το εξωτερικό σύστημα. */
    private String bearer() throws Exception {
        String body = mvc.perform(post("/api/v1/auth/client-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.accessToken");
    }

    private User user(String username, UserStatus status) {
        User u = new User();
        u.setUsername(username);
        u.setEmail(username + "@example.com");
        u.setPassword("{noop}not-used");
        u.setRole(Role.CITIZEN);
        u.setStatus(status);
        u.setCreatedAt(Instant.now());
        return users.save(u);
    }

    private Application application(String protocol, Applicationstatus status, ApplicationType type) {
        Application a = new Application();
        a.setUser(activeCitizen);
        a.setApplicationtype(type);
        a.setStatus(status);
        a.setProtocolnumber(protocol);
        a.setSubmittedAt(Instant.now());
        a.setDescription("προσωπικό κείμενο πολίτη");
        return applications.save(a);
    }
}
