package com.hua.mygov.govapp.it;

import com.hua.mygov.govapp.core.model.entity.ApplicationType;
import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.DocumentRequirement;
import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.ApplicationRepository;
import com.hua.mygov.govapp.core.model.repository.ApplicationTypeRepository;
import com.hua.mygov.govapp.core.model.repository.DepartmentRepository;
import com.hua.mygov.govapp.core.model.repository.DocumentRequirementRepository;
import com.hua.mygov.govapp.core.model.repository.UserRepository;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Β5α/Β5β/Β6γ/Β11β: REST API πολίτη και υπαλλήλου μέσα από ΟΛΗ την αλυσίδα (Spring Security, JWT, controllers,
 * services, PostgreSQL). Κάθε test δείχνει έναν status code: 200, 201, 400, 401, 403, 404, 409.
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
        "FILE_STORAGE_DIR=${java.io.tmpdir}/govapp-it-rest"
})
class RestApiIntegrationTest {

    static final String PASSWORD = "Correct-Horse-42";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @MockitoBean EmailVerificationPort emailVerifier;
    @MockitoBean emailSentPort emailSender;
    @MockitoBean ProcedureReceiverPort mitos;

    @Autowired WebApplicationContext context;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired UserRepository users;
    @Autowired DepartmentRepository departments;
    @Autowired ApplicationTypeRepository types;
    @Autowired DocumentRequirementRepository requirements;
    @Autowired ApplicationRepository applications;

    MockMvc mvc;
    ApplicationType type;              // χωρίς υποχρεωτικά δικαιολογητικά
    ApplicationType typeWithDocument;  // με ένα υποχρεωτικό δικαιολογητικό
    User citizen;
    User otherCitizen;
    User pendingCitizen;
    User employee;
    User employeeOfOtherDepartment;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();

        String s = UUID.randomUUID().toString().substring(0, 8);
        Department department = department("REST τμήμα " + s);
        Department otherDepartment = department("REST άλλο τμήμα " + s);
        type = type("REST τύπος " + s, department);
        typeWithDocument = type("REST τύπος με έγγραφο " + s, department);
        DocumentRequirement requirement = new DocumentRequirement();
        requirement.setApplicationType(typeWithDocument);
        requirement.setName("Ταυτότητα");
        requirement.setMandatory(true);
        requirements.save(requirement);

        citizen = user("maria" + s, Role.CITIZEN, null, UserStatus.ACTIVE);
        otherCitizen = user("nikos" + s, Role.CITIZEN, null, UserStatus.ACTIVE);
        pendingCitizen = user("pending" + s, Role.CITIZEN, null, UserStatus.PENDING);
        employee = user("emp" + s, Role.EMPLOYEE, department, UserStatus.ACTIVE);
        employeeOfOtherDepartment = user("emp2" + s, Role.EMPLOYEE, otherDepartment, UserStatus.ACTIVE);
    }

    // =============================================================== login (200 / 400 / 401)

    @Test
    void login_ok_returnsTokenWithRole_notCached() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(citizen.getUsername(), PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.accessToken", notNullValue()))
                .andExpect(jsonPath("$.tokenType", is("Bearer")))
                .andExpect(jsonPath("$.role", is("CITIZEN")))
                .andExpect(jsonPath("$.userId", is(citizen.getId().intValue())));
    }

    @Test
    void login_wrongPassword_or_unverifiedAccount_is401() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(citizen.getUsername(), "wrong-password")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status", is(401)));
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(pendingCitizen.getUsername(), PASSWORD)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void login_missingPassword_is400() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usernameOrEmail\":\"" + citizen.getUsername() + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)));
    }

    // =============================================================== 401 / 403 (Β6β, Β11β)

    @Test
    void withoutToken_is401() throws Exception {
        mvc.perform(get("/api/v1/requests")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/requests").contentType(MediaType.APPLICATION_JSON).content(submitBody(type.getId())))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/staff/requests/1/decision").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wrongRole_is403() throws Exception {
        String citizenToken = token(citizen);
        String employeeToken = token(employee);

        mvc.perform(post("/api/v1/staff/requests/1/decision").header("Authorization", citizenToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status", is(403)));
        mvc.perform(get("/api/v1/requests").header("Authorization", employeeToken))
                .andExpect(status().isForbidden());
    }

    // =============================================================== πολίτης: 201 / 200 / 400 / 404 / 409

    @Test
    void submit_is201_withLocation_andAppearsInMyRequests() throws Exception {
        String token = token(citizen);

        String body = submit(token, UUID.randomUUID().toString(), submitBody(type.getId()))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/v1/requests/")))
                .andExpect(jsonPath("$.status", is("PENDING")))
                .andExpect(jsonPath("$.protocolNumber", notNullValue()))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.id")).longValue();

        mvc.perform(get("/api/v1/requests").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id", is((int) id)));
        mvc.perform(get("/api/v1/requests/" + id).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.request.id", is((int) id)))
                .andExpect(jsonPath("$.history", hasSize(1)))
                .andExpect(content().string(not(containsString("idempotency"))));
    }

    @Test
    void submit_invalidInput_is400() throws Exception {
        String token = token(citizen);

        submit(token, null, "{\"description\":\"χωρίς τύπο\"}")                 // λείπει applicationTypeId
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("applicationTypeId")));
        submit(token, null, "{ not json")                                       // άκυρο JSON
                .andExpect(status().isBadRequest());
        submit(token, null, submitBody(typeWithDocument.getId()))               // λείπει υποχρεωτικό δικαιολογητικό
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Ταυτότητα")));
    }

    @Test
    void submit_unknownType_is404() throws Exception {
        submit(token(citizen), null, submitBody(999_999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status", is(404)));
    }

    /** A2 μέσω REST: ίδιο key + ίδιο σώμα = ίδιο αίτημα· ίδιο key + άλλο σώμα = 409. */
    @Test
    void submit_idempotencyKey_sameBodySameRequest_otherBody409() throws Exception {
        String token = token(citizen);
        String key = UUID.randomUUID().toString();
        long before = applications.count();

        String first = submit(token, key, submitBody(type.getId())).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String second = submit(token, key, submitBody(type.getId())).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        assertThat((Object) JsonPath.read(second, "$.id")).isEqualTo(JsonPath.read(first, "$.id"));
        assertThat(applications.count()).isEqualTo(before + 1);

        submit(token, key, "{\"applicationTypeId\":" + type.getId() + ",\"description\":\"άλλο περιεχόμενο\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)));
    }

    /** Β6γ: ιδιοκτησία. Αίτημα άλλου πολίτη και ανύπαρκτο αίτημα δίνουν την ΙΔΙΑ απάντηση (404). */
    @Test
    void otherCitizensRequest_is404_likeNonexistent() throws Exception {
        long id = createRequest(token(citizen));
        String otherToken = token(otherCitizen);

        mvc.perform(get("/api/v1/requests/" + id).header("Authorization", otherToken))
                .andExpect(status().isNotFound())
                .andExpect(content().string(not(containsString("\"protocolNumber\""))));
        mvc.perform(get("/api/v1/requests/999999").header("Authorization", otherToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/requests").header("Authorization", otherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    // =============================================================== υπάλληλος: 200 / 400 / 403 / 404 / 409

    @Test
    void decision_approve_is200_thenAgain_is409() throws Exception {
        long id = createRequest(token(citizen));
        String employeeToken = token(employee);

        decide(employeeToken, id, "{\"decision\":\"APPROVE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("APPROVED")))
                .andExpect(jsonPath("$.decidedAt", notNullValue()));
        decide(employeeToken, id, "{\"decision\":\"REJECT\",\"reason\":\"αργότερα\"}")   // ήδη αποφασισμένο (BR-02)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)));

        // Ο πολίτης βλέπει την απόφαση και το ιστορικό
        mvc.perform(get("/api/v1/requests/" + id).header("Authorization", token(citizen)))
                .andExpect(jsonPath("$.request.status", is("APPROVED")))
                .andExpect(jsonPath("$.history", hasSize(2)));
    }

    @Test
    void decision_invalid_is400() throws Exception {
        long id = createRequest(token(citizen));
        String employeeToken = token(employee);

        decide(employeeToken, id, "{\"decision\":\"REJECT\"}")                  // απόρριψη χωρίς αιτιολογία (BR-05)
                .andExpect(status().isBadRequest());
        decide(employeeToken, id, "{\"decision\":\"MAYBE\"}")                   // άγνωστη τιμή
                .andExpect(status().isBadRequest());
        decide(employeeToken, id, "{}")                                         // λείπει η απόφαση
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/staff/requests/abc/decision").header("Authorization", employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isBadRequest());                             // id όχι αριθμός
    }

    @Test
    void decision_otherDepartment_is403_nonexistent_is404() throws Exception {
        long id = createRequest(token(citizen));

        decide(token(employeeOfOtherDepartment), id, "{\"decision\":\"APPROVE\"}")
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/staff/requests/" + id).header("Authorization", token(employeeOfOtherDepartment)))
                .andExpect(status().isForbidden());
        decide(token(employee), 999_999L, "{\"decision\":\"APPROVE\"}")
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/staff/requests/" + id).header("Authorization", token(employee)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.request.id", is((int) id)));
    }

    // =============================================================== helpers

    private ResultActions submit(String token, String idempotencyKey, String json) throws Exception {
        var request = post("/api/v1/requests").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(json);
        if (idempotencyKey != null) {
            request = request.header("Idempotency-Key", idempotencyKey);
        }
        return mvc.perform(request);
    }

    private ResultActions decide(String token, long id, String json) throws Exception {
        return mvc.perform(post("/api/v1/staff/requests/" + id + "/decision").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private long createRequest(String citizenToken) throws Exception {
        String body = submit(citizenToken, UUID.randomUUID().toString(), submitBody(type.getId()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private static String submitBody(long typeId) {
        return "{\"applicationTypeId\":" + typeId + ",\"description\":\"Πιστοποιητικό για τράπεζα\"}";
    }

    private static String credentials(String username, String password) {
        return "{\"usernameOrEmail\":\"" + username + "\",\"password\":\"" + password + "\"}";
    }

    /** Token από το ίδιο το endpoint σύνδεσης, όπως θα το έπαιρνε ένας client. */
    private String token(User user) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(user.getUsername(), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.accessToken");
    }

    private Department department(String name) {
        Department d = new Department();
        d.setName(name);
        return departments.save(d);
    }

    private ApplicationType type(String name, Department department) {
        ApplicationType t = new ApplicationType();
        t.setName(name);
        t.setDepartment(department);
        t.setDeadlineDays(10);
        t.setActive(true);
        return types.save(t);
    }

    private User user(String username, Role role, Department department, UserStatus status) {
        User u = new User();
        u.setUsername(username);
        u.setEmail(username + "@example.com");
        u.setPassword(passwordEncoder.encode(PASSWORD));
        u.setRole(role);
        u.setStatus(status);
        u.setDepartment(department);
        u.setCreatedAt(Instant.now());
        return users.save(u);
    }
}
