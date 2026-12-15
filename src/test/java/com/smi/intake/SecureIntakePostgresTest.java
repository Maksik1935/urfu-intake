package com.smi.intake;

import com.smi.intake.attachment.dao.repo.AttachmentRepository;
import com.smi.intake.attachment.storage.AttachmentDeletionQueue;
import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.dao.repo.AuditEventRepository;
import com.smi.intake.auth.AuthUser;
import com.smi.intake.auth.dao.repo.AccessGrantRepository;
import com.smi.intake.auth.svc.AccessLinkService;
import com.smi.intake.request.constants.SubmissionStatus;
import com.smi.intake.request.dao.entity.IntakeRequest;
import com.smi.intake.request.dao.repo.IntakeRequestRepository;
import com.smi.intake.request.svc.ClientRequestService;
import com.smi.intake.request.svc.IntakeRequestService;
import com.smi.intake.retention.RetentionService;
import com.smi.intake.user.constants.UserRole;
import com.smi.intake.user.dao.entity.UserAccount;
import com.smi.intake.user.svc.UserAccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestContext;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.AbstractTestExecutionListener;
import org.springframework.test.context.support.DirtiesContextTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Сквозные сценарии на отдельной схеме PostgreSQL. */
@SpringBootTest
@ActiveProfiles("test")
@DirtiesContext
@TestExecutionListeners(value = SecureIntakePostgresTest.Cleanup.class,
        mergeMode = TestExecutionListeners.MergeMode.MERGE_WITH_DEFAULTS)
@EnabledIfEnvironmentVariable(named = "INTAKE_TEST_DB_URL", matches = "jdbc:postgresql:.+")
class SecureIntakePostgresTest {

    private static final String SCHEMA = "intake_test_" + UUID.randomUUID().toString().replace("-", "");
    private static final AtomicInteger ACCOUNT_NUMBER = new AtomicInteger();
    private static final String PASSWORD = "synthetic-password";
    private static final String CLIENT = "/api/v1/client/requests/";
    private static final String REVIEWER = "/api/v1/reviewer/requests/";
    private static final String ADMIN = "/api/v1/admin/requests/";
    private static final String DRAFT = """
            {"subject":"O'Neil","summary":"<b>Summary</b>","details":"Details","submissionStatus":"SUBMITTED"}
            """;
    private static final byte[] PDF = "%PDF-1.7 synthetic".getBytes(StandardCharsets.US_ASCII);
    private static Path storageDirectory;
    private static boolean schemaCreated;

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private UserAccountService users;
    @Autowired
    private IntakeRequestService requests;
    @Autowired
    private ClientRequestService clientRequests;
    @Autowired
    private IntakeRequestRepository requestRepository;
    @Autowired
    private AccessLinkService links;
    @Autowired
    private AccessGrantRepository grants;
    @Autowired
    private AuditEventRepository audit;
    @Autowired
    private AttachmentRepository attachments;
    @Autowired
    private RetentionService retention;
    @Autowired
    private AttachmentDeletionQueue deletionQueue;
    @Autowired
    private JdbcTemplate jdbc;

    private MockMvc mvc;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) throws SQLException, IOException {
        executeDdl("create schema " + SCHEMA);
        schemaCreated = true;
        storageDirectory = Files.createTempDirectory("secure-intake-test-");

        registry.add("spring.datasource.url", () -> System.getenv("INTAKE_TEST_DB_URL"));
        registry.add("spring.datasource.username", () -> databaseVariable("USER", "postgres"));
        registry.add("spring.datasource.password", () -> databaseVariable("PASSWORD", ""));
        registry.add("spring.datasource.hikari.schema", () -> SCHEMA);
        registry.add("app.attachments.directory", () -> storageDirectory.toString());
        registry.add("app.retention.cleanup-cron", () -> "-");
    }

    static class Cleanup extends AbstractTestExecutionListener {

        @Override
        public int getOrder() {
            // После @DirtiesContext пул соединений и фоновые задачи уже остановлены.
            return DirtiesContextTestExecutionListener.ORDER - 1;
        }

        @Override
        public void afterTestClass(TestContext testContext) throws SQLException, IOException {
            if (schemaCreated) {
                executeDdl("drop schema " + SCHEMA + " cascade");
            }
            if (storageDirectory != null) {
                try (var files = Files.list(storageDirectory)) {
                    for (Path file : files.toList()) {
                        Files.deleteIfExists(file);
                    }
                }
                Files.deleteIfExists(storageDirectory);
            }
        }
    }

    @BeforeEach
    void configureMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void publicPageHasContentSecurityPolicy() throws Exception {
        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", allOf(
                        containsString("default-src 'self'"),
                        containsString("script-src 'self'"),
                        containsString("style-src 'self'"),
                        containsString("frame-ancestors 'none'"),
                        containsString("object-src 'none'"),
                        containsString("base-uri 'none'")
                )));
    }

    @Test
    void schemaChecksApplyToExistingTablesAndAllowRepeatedInitialization() {
        var request = createRequest(account(UserRole.REVIEWER));
        jdbc.execute("alter table user_account drop constraint user_account_role_check");
        var schema = new ResourceDatabasePopulator(new ClassPathResource("schema.sql"));
        schema.execute(jdbc.getDataSource());
        schema.execute(jdbc.getDataSource());

        assertCheckViolation(() -> jdbc.update("update user_account set role = ?, password_hash = ? where id = ?",
                "UNKNOWN", "synthetic-hash", request.getClient().getId()));
        assertCheckViolation(() -> jdbc.update("update intake_request set submission_status = ? where id = ?",
                "UNKNOWN", request.getId()));
        assertCheckViolation(() -> jdbc.update("update intake_request set review_status = ? where id = ?",
                "IN_REVIEW", request.getId()));

        String insertAttachment = """
                insert into attachment (id, request_id, original_filename, storage_key, file_type, size_bytes, sha256, created_at)
                values (?, ?, 'test.pdf', ?, ?, ?, ?, current_timestamp)
                """;
        for (long size : new long[]{-1, 0, 5L * 1024 * 1024 + 1}) {
            assertCheckViolation(() -> jdbc.update(insertAttachment,
                    UUID.randomUUID(), request.getId(), UUID.randomUUID().toString(), "PDF", size, "0".repeat(64)));
        }
        assertCheckViolation(() -> jdbc.update(insertAttachment,
                UUID.randomUUID(), request.getId(), UUID.randomUUID().toString(), "UNKNOWN", 100, "0".repeat(64)));
    }

    private void assertCheckViolation(Runnable operation) {
        var error = assertThrows(DataIntegrityViolationException.class, operation::run);
        assertEquals("23514", assertInstanceOf(SQLException.class, error.getMostSpecificCause()).getSQLState());
    }

    @Test
    void clientSubmitsThenOnlyAssignedReviewerCanReadAndReview() throws Exception {
        UserAccount reviewer = account(UserRole.REVIEWER);
        UUID id = createRequest(reviewer).getId();
        var issued = links.create(id);
        MockHttpSession session = redeem(issued.token());

        assertNotEquals(issued.token(), grants.findById(issued.grantId()).orElseThrow().getTokenHash());
        mvc.perform(get(CLIENT + id).session(session)).andExpect(status().isOk());
        mvc.perform(post(CLIENT + id + "/submit").session(session).with(csrf()))
                .andExpect(status().isBadRequest());
        mvc.perform(get(REVIEWER + id).with(user(AuthUser.from(reviewer)))).andExpect(status().isNotFound());
        mvc.perform(put(CLIENT + id).session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(DRAFT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionStatus").value("DRAFT"))
                .andExpect(jsonPath("$.subject").value("O'Neil"))
                .andExpect(jsonPath("$.summary").value("<b>Summary</b>"));
        mvc.perform(multipart(CLIENT + id + "/attachments")
                        .file(new MockMultipartFile("file", "test.pdf", "application/pdf", PDF))
                        .session(session).with(csrf()))
                .andExpect(status().isCreated());
        UUID attachmentId = attachments.findAllByRequest_IdOrderByCreatedAtAsc(id).getFirst().getId();

        mvc.perform(post(CLIENT + id + "/submit").session(session).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionStatus").value("SUBMITTED"));
        mvc.perform(get(REVIEWER + id).with(user(AuthUser.from(account(UserRole.REVIEWER)))))
                .andExpect(status().isNotFound());
        mvc.perform(get(REVIEWER + id + "/attachments/" + attachmentId).with(user(AuthUser.from(reviewer))))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment")))
                .andExpect(content().bytes(PDF));
        mvc.perform(put(REVIEWER + id + "/review-status").with(user(AuthUser.from(reviewer))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"IN_REVIEW\"}"))
                .andExpect(status().isOk());
        mvc.perform(post(REVIEWER + id + "/comments").with(user(AuthUser.from(reviewer))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"Reviewed\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorName").value(reviewer.getDisplayName()));

        assertAudit(AuditEventType.REQUEST_SUBMITTED, id);
        assertAudit(AuditEventType.ATTACHMENT_DOWNLOADED, attachmentId);
        assertAudit(AuditEventType.REVIEW_STATUS_CHANGED, id);
        assertAudit(AuditEventType.ACCESS_DENIED, id);
    }

    @Test
    void linksUseTheDatabaseClockAndCanBeRedeemedAtMostOnce() throws Exception {
        var request = createRequest(account(UserRole.REVIEWER));
        var active = links.create(request.getId());
        var expired = links.create(request.getId());
        var revoked = links.create(request.getId());
        jdbc.update("""
                update access_grant
                set created_at = current_timestamp - interval '16 minutes',
                    expires_at = current_timestamp - interval '1 minute'
                where id = ?
                """, expired.grantId());
        mvc.perform(delete(ADMIN + request.getId() + "/access-links/" + revoked.grantId())
                        .with(user(AuthUser.from(account(UserRole.ADMIN)))).with(csrf()))
                .andExpect(status().isNoContent());

        var race = concurrently(() -> redemptionStatus(active.token()), () -> redemptionStatus(active.token()));
        assertEquals(List.of(204, 401), race.stream().sorted().toList());
        assertEquals(401, redemptionStatus(expired.token()));
        assertEquals(401, redemptionStatus(revoked.token()));
        assertEquals(401, redemptionStatus("unknown-test-token"));
        assertAudit(AuditEventType.ACCESS_LINK_CONSUMED, active.grantId());
        assertAudit(AuditEventType.ACCESS_LINK_REVOKED, revoked.grantId());
    }

    @Test
    void adminLoginAndRequestViewAreAuditedWithoutRecordingCredentials() throws Exception {
        var admin = account(UserRole.ADMIN);
        var request = createRequest(account(UserRole.REVIEWER));
        var issued = links.create(request.getId());

        mvc.perform(post("/api/v1/auth/login").with(csrf())
                        .param("email", admin.getEmail()).param("password", "incorrect-test-password"))
                .andExpect(status().isUnauthorized());
        var login = mvc.perform(post("/api/v1/auth/login").with(csrf())
                        .param("email", admin.getEmail()).param("password", PASSWORD))
                .andExpect(status().isNoContent()).andReturn();
        var session = (MockHttpSession) login.getRequest().getSession(false);
        mvc.perform(get(ADMIN + request.getId()).session(session)).andExpect(status().isOk());

        assertAudit(AuditEventType.REQUEST_VIEWED, request.getId());
        var events = audit.findTop500ByOrderByOccurredAtDesc();
        assertTrue(events.stream().anyMatch(event -> event.getEventType() == AuditEventType.AUTHENTICATION_FAILED));
        assertTrue(events.stream().anyMatch(event -> event.getEventType() == AuditEventType.LOGIN_SUCCESS
                && admin.getId().equals(event.getActorUserId())));
        assertTrue(events.stream().map(event -> event.getDetails()).filter(java.util.Objects::nonNull)
                .noneMatch(details -> details.contains(issued.token()) || details.contains(PASSWORD)
                        || details.contains("incorrect-test-password")));
    }

    @Test
    void clientSessionStaysScopedToOneRequestEvenForTheSameOwner() throws Exception {
        var first = createRequest(account(UserRole.REVIEWER));
        var second = requests.create(first.getClient().getId(), first.getReviewer().getId());
        MockHttpSession session = redeem(links.create(first.getId()).token());

        mvc.perform(get(CLIENT + second.getId()).session(session)).andExpect(status().isNotFound());
        mvc.perform(get(CLIENT + second.getId() + "/attachments").session(session)).andExpect(status().isNotFound());
        assertAudit(AuditEventType.ACCESS_DENIED, second.getId());
    }

    @Test
    void racingUpdateDeleteAndSubmitLeaveOnlyAValidFinalState() throws Exception {
        var request = createRequest(account(UserRole.REVIEWER));
        UUID id = request.getId();
        AuthUser client = AuthUser.client(request.getClient(), id);
        clientRequests.updateDraft(id, client, "Original", "Summary", "Details");

        List<Integer> statuses = concurrently(
                () -> serviceStatus(() -> clientRequests.submit(id, client)),
                () -> serviceStatus(() -> clientRequests.updateDraft(id, client, "Updated", "Summary", "Details")),
                () -> serviceStatus(() -> clientRequests.deleteDraft(id, client)));
        var remaining = requestRepository.findById(id);
        assertTrue(statuses.stream().allMatch(status -> status == 200 || status == 404 || status == 409));
        assertEquals(remaining.isPresent() ? 200 : 404, statuses.get(0));
        assertEquals(remaining.isPresent() ? 409 : 200, statuses.get(2));
        if (remaining.isPresent()) {
            assertEquals(SubmissionStatus.SUBMITTED, remaining.get().getSubmissionStatus());
            assertEquals(statuses.get(1) == 200 ? "Updated" : "Original", remaining.get().getSubject());
            assertEquals(409, serviceStatus(() -> clientRequests.updateDraft(id, client, "Later", "Summary", "Details")));
            assertEquals(409, serviceStatus(() -> clientRequests.deleteDraft(id, client)));
        }
    }

    @Test
    void adminCanDeleteRequestAndItsClientSessionCanNoLongerReadIt() throws Exception {
        var request = createRequest(account(UserRole.REVIEWER));
        var issued = links.create(request.getId());
        var session = redeem(issued.token());

        mvc.perform(delete(ADMIN + request.getId())
                        .with(user(AuthUser.from(account(UserRole.ADMIN)))).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get(CLIENT + request.getId()).session(session)).andExpect(status().isNotFound());

        assertFalse(grants.existsById(issued.grantId()));
        assertAudit(AuditEventType.REQUEST_DELETED, request.getId());
    }

    @Test
    void retentionPurgesExpiredDraftAndSubmissionWithTheirFilesAndGrants() throws Exception {
        var reviewer = account(UserRole.REVIEWER);
        var draft = createRequest(reviewer);
        var submitted = createRequest(reviewer);
        var fresh = createRequest(reviewer);
        var draftLink = links.create(draft.getId());
        var session = redeem(draftLink.token());
        mvc.perform(multipart(CLIENT + draft.getId() + "/attachments")
                        .file(new MockMultipartFile("file", "test.pdf", "application/pdf", PDF))
                        .session(session).with(csrf()))
                .andExpect(status().isCreated());
        var attachment = attachments.findAllByRequest_IdOrderByCreatedAtAsc(draft.getId()).getFirst();
        assertTrue(Files.exists(storageDirectory.resolve(attachment.getStorageKey())));

        var submittedClient = AuthUser.client(submitted.getClient(), submitted.getId());
        clientRequests.updateDraft(submitted.getId(), submittedClient, "Submitted", "Summary", "Details");
        clientRequests.submit(submitted.getId(), submittedClient);
        jdbc.update("update intake_request set updated_at = current_timestamp - interval '8 days' where id = ?", draft.getId());
        jdbc.update("update intake_request set submitted_at = current_timestamp - interval '31 days' where id = ?",
                submitted.getId());

        retention.purgeExpired();
        deletionQueue.deleteQueuedFiles();

        assertFalse(requestRepository.existsById(draft.getId()));
        assertFalse(requestRepository.existsById(submitted.getId()));
        assertTrue(requestRepository.existsById(fresh.getId()));
        assertFalse(grants.existsById(draftLink.grantId()));
        assertFalse(attachments.existsById(attachment.getId()));
        assertFalse(Files.exists(storageDirectory.resolve(attachment.getStorageKey())));
        assertAudit(AuditEventType.REQUEST_DELETED, draft.getId());
        assertAudit(AuditEventType.REQUEST_DELETED, submitted.getId());
    }

    private MockHttpSession redeem(String token) throws Exception {
        var result = mvc.perform(post("/api/v1/auth/access-link").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isNoContent()).andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private int redemptionStatus(String token) throws Exception {
        return mvc.perform(post("/api/v1/auth/access-link").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"))
                .andReturn().getResponse().getStatus();
    }

    private IntakeRequest createRequest(UserAccount reviewer) {
        return requests.create(account(UserRole.CLIENT).getId(), reviewer.getId());
    }

    private UserAccount account(UserRole role) {
        int number = ACCOUNT_NUMBER.incrementAndGet();
        return users.create("user" + number + "@test.local", "User " + number, role, PASSWORD);
    }

    private void assertAudit(AuditEventType type, UUID targetId) {
        assertTrue(audit.findTop500ByOrderByOccurredAtDesc().stream()
                .anyMatch(event -> event.getEventType() == type && targetId.equals(event.getTargetId())));
    }

    private static int serviceStatus(Runnable operation) {
        try {
            operation.run();
            return 200;
        } catch (ResponseStatusException e) {
            return e.getStatusCode().value();
        }
    }

    @SafeVarargs
    private static List<Integer> concurrently(Callable<Integer>... operations) throws Exception {
        var barrier = new CyclicBarrier(operations.length);
        try (var executor = Executors.newFixedThreadPool(operations.length)) {
            var tasks = Arrays.stream(operations)
                    .map(operation -> executor.submit(() -> {
                        barrier.await(10, TimeUnit.SECONDS);
                        return operation.call();
                    })).toList();
            var statuses = new ArrayList<Integer>();
            for (var task : tasks) {
                statuses.add(task.get(20, TimeUnit.SECONDS));
            }
            return statuses;
        }
    }

    private static void executeDdl(String sql) throws SQLException {
        try (var connection = DriverManager.getConnection(System.getenv("INTAKE_TEST_DB_URL"),
                databaseVariable("USER", "postgres"), databaseVariable("PASSWORD", ""));
             var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static String databaseVariable(String property, String fallback) {
        return System.getenv().getOrDefault("INTAKE_TEST_DB_" + property, fallback);
    }
}
