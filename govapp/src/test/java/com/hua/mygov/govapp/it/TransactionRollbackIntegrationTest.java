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
import com.hua.mygov.govapp.core.model.repository.DocumentRepository;
import com.hua.mygov.govapp.core.model.repository.StatusHistoryRepository;
import com.hua.mygov.govapp.core.model.repository.UserRepository;
import com.hua.mygov.govapp.core.service.features.request.RequestSubmissionService;
import com.hua.mygov.govapp.core.service.features.request.StaffRequestService;
import com.hua.mygov.govapp.core.service.model.FileUpload;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.Decision;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.SubmitApplicationCommand;
import com.hua.mygov.govapp.integration.ports.EmailVerificationPort;
import com.hua.mygov.govapp.integration.ports.ProcedureReceiverPort;
import com.hua.mygov.govapp.integration.ports.emailSentPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Β3β: forced failure μέσα σε {@code @Transactional} use case αποδεικνύει rollback ΟΛΩΝ των σχετιζόμενων μεταβολών,
 * σε πραγματική PostgreSQL (όχι mocks).
 * <p>
 * Πώς προκαλείται η αποτυχία: ένα trigger, που υπάρχει ΜΟΝΟ σε αυτό το test, κάνει {@code RAISE EXCEPTION} στο INSERT του
 * {@code status_history} όταν το αίτημα έχει περιγραφή {@value #FORCE} ή η αιτιολογία είναι {@value #FORCE}. Το INSERT του
 * ιστορικού είναι η ΤΕΛΕΥΤΑΙΑ εγγραφή της συναλλαγής, άρα όταν αποτυγχάνει έχουν ήδη γραφτεί (μέσα στη συναλλαγή) το αίτημα
 * και τα δικαιολογητικά. Το test δείχνει ότι μετά την αποτυχία δεν έχει μείνει τίποτα από αυτά.
 * <ul>
 *   <li>TX-1 (υποβολή): application + document × N + status_history, και τα αρχεία στον δίσκο.</li>
 *   <li>TX-2 (απόφαση): UPDATE application + INSERT status_history.</li>
 * </ul>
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
        "FILE_STORAGE_DIR=${java.io.tmpdir}/govapp-it-rollback"
})
class TransactionRollbackIntegrationTest {

    static final String FORCE = "FORCE_ROLLBACK";
    static final byte[] PDF = "%PDF-1.4\n% test\n".getBytes(StandardCharsets.US_ASCII);

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @MockitoBean EmailVerificationPort emailVerifier;
    @MockitoBean emailSentPort emailSender;
    @MockitoBean ProcedureReceiverPort mitos;

    @Autowired RequestSubmissionService requestSubmissionService;
    @Autowired StaffRequestService staffRequestService;
    @Autowired ApplicationRepository applications;
    @Autowired ApplicationTypeRepository types;
    @Autowired DepartmentRepository departments;
    @Autowired DocumentRepository documents;
    @Autowired StatusHistoryRepository history;
    @Autowired UserRepository users;
    @Autowired JdbcTemplate jdbc;

    @Value("${FILE_STORAGE_DIR}")
    String storageDir;

    ApplicationType type;
    User citizen;
    User employee;

    @BeforeEach
    void setUp() {
        installFailureTrigger();

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Department department = new Department();
        department.setName("Rollback τμήμα " + suffix);
        department = departments.save(department);
        type = new ApplicationType();
        type.setName("Rollback τύπος " + suffix);
        type.setDepartment(department);
        type.setDeadlineDays(10);
        type.setActive(true);
        type = types.save(type);
        citizen = user("citizen" + suffix, Role.CITIZEN, null);
        employee = user("employee" + suffix, Role.EMPLOYEE, department);
    }

    @Test
    void submit_withoutFailure_writesApplicationDocumentsHistoryAndFiles() throws IOException {
        long filesBefore = countFiles();
        long outboxBefore = outboxRows();

        Application app = requestSubmissionService.submit(citizen.getId(), new SubmitApplicationCommand(
                type.getId(), "κανονική υποβολή", List.of(pdf("a.pdf"), pdf("b.pdf")), UUID.randomUUID().toString()));

        assertThat(applications.findById(app.getId())).isPresent();
        assertThat(documents.findByApplicationId(app.getId())).hasSize(2);
        assertThat(history.findByApplicationIdOrderByChangedAtAsc(app.getId())).hasSize(1);
        assertThat(countFiles()).isEqualTo(filesBefore + 2);
        assertThat(outboxRows()).as("μία γραμμή outbox με το commit").isEqualTo(outboxBefore + 1);
    }

    /**
     - TX-1: αποτυχία στο INSERT του ιστορικού, ΑΦΟΥ έχουν γραφτεί το αίτημα και 2 δικαιολογητικά.
     - Αποτέλεσμα: κανένα αίτημα, κανένα δικαιολογητικό, κανένα ιστορικό, κανένα αρχείο. Ούτε το idempotency key
     - μένει, άρα ο πολίτης μπορεί να ξαναπροσπαθήσει με το ίδιο κλειδί.
     */
    @Test
    void submit_failureAtLastWrite_rollsBackApplicationAndDocuments_andDeletesFiles() throws IOException {
        long applicationsBefore = applications.count();
        long documentsBefore = documents.count();
        long historyBefore = history.count();
        long filesBefore = countFiles();
        long outboxBefore = outboxRows();
        String key = UUID.randomUUID().toString();

        assertThatThrownBy(() -> requestSubmissionService.submit(citizen.getId(), new SubmitApplicationCommand(
                type.getId(), FORCE, List.of(pdf("a.pdf"), pdf("b.pdf")), key)))
                .hasStackTraceContaining("forced failure");

        assertThat(applications.count()).as("αίτημα").isEqualTo(applicationsBefore);
        assertThat(documents.count()).as("δικαιολογητικά").isEqualTo(documentsBefore);
        assertThat(history.count()).as("ιστορικό").isEqualTo(historyBefore);
        assertThat(applications.findByIdempotencyKey(key)).as("idempotency key").isEmpty();
        assertThat(countFiles()).as("αρχεία στον δίσκο (και στο tmp/)").isEqualTo(filesBefore);
        assertThat(outboxRows()).as("καμία γραμμή outbox μετά το rollback").isEqualTo(outboxBefore);

        // Επανάληψη από τον πολίτη με το ΙΔΙΟ κλειδί: δημιουργείται κανονικά (δεν υπάρχει «μισό» αίτημα να επιστραφεί)
        Application retry = requestSubmissionService.submit(citizen.getId(), new SubmitApplicationCommand(
                type.getId(), "δεύτερη προσπάθεια", List.of(pdf("a.pdf")), key));
        assertThat(retry.getStatus()).isEqualTo(Applicationstatus.PENDING);
        assertThat(documents.findByApplicationId(retry.getId())).hasSize(1);
        assertThat(history.findByApplicationIdOrderByChangedAtAsc(retry.getId())).hasSize(1);
    }

    /**
     - TX-2: η απόφαση κάνει UPDATE του αιτήματος και INSERT στο ιστορικό. Αποτυχία στο INSERT: το αίτημα μένει PENDING,
     - χωρίς ημερομηνία και αιτιολογία απόφασης, με ένα μόνο ιστορικό (της υποβολής). Μετά η απόφαση γίνεται κανονικά.
     */
    @Test
    void decide_failureAtHistoryInsert_keepsApplicationPending() {
        Application app = requestSubmissionService.submit(citizen.getId(), new SubmitApplicationCommand(
                type.getId(), "για απόφαση", List.of(), UUID.randomUUID().toString()));
        long outboxBefore = outboxRows();

        assertThatThrownBy(() -> staffRequestService.decide(employee.getId(), app.getId(), Decision.REJECT, FORCE))
                .hasStackTraceContaining("forced failure");

        Application reloaded = applications.findById(app.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(Applicationstatus.PENDING);
        assertThat(reloaded.getDecidedAt()).isNull();
        assertThat(reloaded.getDecisionReason()).isNull();
        assertThat(history.findByApplicationIdOrderByChangedAtAsc(app.getId())).hasSize(1);
        assertThat(outboxRows()).as("η αποτυχημένη απόφαση δεν αφήνει γραμμή").isEqualTo(outboxBefore);

        // Το rollback απελευθέρωσε και το lock (FOR UPDATE): η επόμενη απόφαση περνά
        staffRequestService.decide(employee.getId(), app.getId(), Decision.REJECT, "Ελλιπή στοιχεία");
        assertThat(applications.findById(app.getId()).orElseThrow().getStatus()).isEqualTo(Applicationstatus.REJECTED);
        assertThat(history.findByApplicationIdOrderByChangedAtAsc(app.getId())).hasSize(2);
    }

    // ---------- helpers ----------

    /** Trigger ΜΟΝΟ για το test: αποτυχία στο INSERT του ιστορικού για τα αιτήματα/αιτιολογίες με την ένδειξη FORCE. */
    private void installFailureTrigger() {
        jdbc.execute("""
                CREATE OR REPLACE FUNCTION it_force_rollback() RETURNS trigger AS $$
                BEGIN
                    IF NEW.reason = '%1$s'
                       OR EXISTS (SELECT 1 FROM application a WHERE a.id = NEW.application_id AND a.description = '%1$s') THEN
                        RAISE EXCEPTION 'IT: forced failure on status_history insert';
                    END IF;
                    RETURN NEW;
                END
                $$ LANGUAGE plpgsql
                """.formatted(FORCE));
        jdbc.execute("DROP TRIGGER IF EXISTS it_force_rollback ON status_history");
        jdbc.execute("CREATE TRIGGER it_force_rollback BEFORE INSERT ON status_history "
                + "FOR EACH ROW EXECUTE FUNCTION it_force_rollback()");
    }

    private long countFiles() throws IOException {
        Path root = Path.of(storageDir);
        if (!Files.exists(root)) {
            return 0;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            return paths.filter(Files::isRegularFile).count();
        }
    }

    private static FileUpload pdf(String name) {
        return new FileUpload(name, "application/pdf", PDF.length, PDF, "Έγγραφο");
    }

    private User user(String username, Role role, Department department) {
        User u = new User();
        u.setUsername(username);
        u.setEmail(username + "@example.com");
        u.setPassword("{noop}not-used");
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        u.setDepartment(department);
        u.setCreatedAt(Instant.now());
        return users.save(u);
    }

    private long outboxRows() {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_event", Long.class);
    }
}
