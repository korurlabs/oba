package com.korur.oba.support;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 3. Java SDK
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.settings.service.SettingsService;
import com.korur.oba.apps.skills.signing.helper.SigningKeyProvider;
import com.korur.oba.connect.cloudflare.validator.CloudflareAccessTokenValidator;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.mock_data.GithubWebhookMocks;
import com.korur.oba.connect.realtime.service.RealtimeSignalBus;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.repository.UserRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.repository.OrganizationMemberRepository;
import com.korur.oba.shrine.organization.repository.OrganizationRepository;

/**
 * Base of every integration test: the whole application, started the way production starts it.
 * Its configuration is application.properties resolved from the environment, so the database,
 * the storage and the secrets are those of the stack the environment names, and Flyway migrates
 * that database on startup. Only the Keycloak decoder is replaced (see
 * {@link TestJwtDecoderConfiguration}), so a test never needs a live issuer. Spring caches the
 * context, so the application starts once per run for every class that adds nothing to it.
 *
 * The database is shared by every test and by anything else that uses it, and no test cleans it:
 * each test creates its own organization and users with random ids and reads only its own rows.
 * Tests commit real transactions, because the race tests and the scheduled jobs could not see
 * rows a per-test rollback would hide.
 *
 * Every subclass shares this one context, so whatever a single class needs that leaves the others
 * unaffected lives here instead of in a context of its own:
 * - a real server on a random port next to MockMvc, for the tests of streamed responses, whose async
 *   dispatch MockMvc does not run;
 * - a one-second session-stream heartbeat, so a test can see the periodic send;
 * - a {@link SettingsService} spy, which delegates to the real bean until a test stubs it and is
 *   reset after every test;
 * - signing keys generated for the run, the current one and the one it replaced, so the key rotation
 *   is tested without committed key material. Production also signs with a configured key.
 * - a GitHub webhook secret generated for the run, with an installation and an organization, so the
 *   webhook chain is tested end to end. The App's id and key stay unset, so pull request sharing and
 *   every call to GitHub stay off.
 * - {@link GithubClient}, {@link GithubApprovalsClient} and {@link GithubReviewerClient} spies, which
 *   delegate to the real beans, and so call no GitHub, until a test stubs them, and are reset after every
 *   test; the pull request approval and agent review tests stub them to stand in for GitHub;
 * - a {@link RealtimeSignalBus} spy, which delegates to the real bean until a test stubs it and is reset
 *   after every test, so a test can see which signals a change publishes without opening a socket. Other
 *   tests and background work publish through it too, so a test matches on its own user and organization ids;
 * - a {@link CloudflareAccessTokenValidator} spy, which delegates to the real bean until a test stubs it and
 *   is reset after every test, so the Cloudflare posture chain is tested without a Cloudflare team's keys;
 * - an approval list of one repository, {@link #APPROVAL_REPOSITORY}, for those tests.
 * - a Euro Office editor secret generated for the run, with its addresses, so the editor's download
 *   and save callback are tested end to end; the editor's file cache is {@link EuroOfficeFileServerStub}.
 * - the statement recorder of {@link RequestStatementsConfiguration}, so a test can count the SQL of its own
 *   request without that of the scheduled jobs; it records nothing until a test asks.
 * Only a class that needs a setting the others cannot live with (a short stream timeout) declares
 * its own {@code @SpringBootTest} and so starts a second context.
 *
 * Run locally from projects/oba/backend: {@code docker compose up -d}, then
 * {@code kagi run --path /oba/api --env testing -- mvn verify}. Run {@code docker compose down -v}
 * first for an empty database. {@code mvn test} runs the unit tests only and needs neither.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"skills.session.stream.heartbeat=PT1S", "oba.skills.agent-pull-requests.sweep-enabled=false"})
@AutoConfigureMockMvc
@Import({TestJwtDecoderConfiguration.class, RequestStatementsConfiguration.class})
@MockitoSpyBean(types = {SettingsService.class, GithubClient.class, GithubApprovalsClient.class,
        GithubReviewerClient.class, RealtimeSignalBus.class, CloudflareAccessTokenValidator.class})
public abstract class ObaIntegrationTest {

    protected static final String SIGNING_KEY_ID = "test-current";
    protected static final String PREVIOUS_SIGNING_KEY_ID = "test-previous";
    protected static final String PREVIOUS_SIGNING_KEY_VALID_TO = "2099-01-01T00:00:00Z";
    protected static final KeyPair SIGNING_KEY = generateSigningKey();
    protected static final KeyPair PREVIOUS_SIGNING_KEY = generateSigningKey();
    protected static final String GITHUB_WEBHOOK_SECRET = "webhook-" + UUID.randomUUID();
    protected static final UUID GITHUB_WEBHOOK_ORGANIZATION_ID = UUID.randomUUID();
    protected static final String EURO_OFFICE_JWT_SECRET = "euro-office-" + UUID.randomUUID();
    protected static final String EURO_OFFICE_BACKEND_URL = "http://oba-api.test";
    public static final String APPROVAL_REPOSITORY = "korurlabs/approval-it";

    private static KeyPair generateSigningKey() {
        try {
            return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void signingKeys(DynamicPropertyRegistry registry) {
        registry.add("skills.config.signing.private-key", () -> Base64.getEncoder().encodeToString(SIGNING_KEY.getPrivate().getEncoded()));
        registry.add("skills.config.signing.key-id", () -> SIGNING_KEY_ID);
        registry.add("skills.config.signing.previous-public-key", () -> SigningKeyProvider.rawPublicKey(PREVIOUS_SIGNING_KEY.getPublic()));
        registry.add("skills.config.signing.previous-key-id", () -> PREVIOUS_SIGNING_KEY_ID);
        registry.add("skills.config.signing.previous-valid-to", () -> PREVIOUS_SIGNING_KEY_VALID_TO);
    }

    @DynamicPropertySource
    static void githubWebhook(DynamicPropertyRegistry registry) {
        registry.add("oba.integrations.github.webhook-secret", () -> GITHUB_WEBHOOK_SECRET);
        registry.add("oba.integrations.github.installation-id", () -> GithubWebhookMocks.INSTALLATION_ID);
        registry.add("oba.integrations.github.organization-id", GITHUB_WEBHOOK_ORGANIZATION_ID::toString);
    }

    @DynamicPropertySource
    static void euroOffice(DynamicPropertyRegistry registry) {
        registry.add("oba.integrations.euro-office.public-url", () -> "https://otak.test/office");
        registry.add("oba.integrations.euro-office.internal-url", EuroOfficeFileServerStub::url);
        registry.add("oba.integrations.euro-office.backend-url", () -> EURO_OFFICE_BACKEND_URL);
        registry.add("oba.integrations.euro-office.jwt-secret", () -> EURO_OFFICE_JWT_SECRET);
    }

    @DynamicPropertySource
    static void pullRequestApprovals(DynamicPropertyRegistry registry) {
        registry.add("oba.kazan.pull-request-approvals.repositories", () -> APPROVAL_REPOSITORY);
    }

    @Autowired
    protected MockMvc mockMvc;
    @Autowired
    protected JdbcTemplate jdbcTemplate;
    @Autowired
    protected UserRepository userRepository;
    @Autowired
    protected OrganizationRepository organizationRepository;
    @Autowired
    protected OrganizationMemberRepository organizationMemberRepository;

    /**
     * The organization the GitHub App is configured for exists, as it does in production, so what a
     * webhook delivery writes for it, such as the pusher of a pull request, meets its foreign key.
     */
    @BeforeEach
    void ensureGithubWebhookOrganization() {
        jdbcTemplate.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, 'GitHub App organization', "
                + "'ACTIVE'::shrine_organization_status_enum) ON CONFLICT (id) DO NOTHING", GITHUB_WEBHOOK_ORGANIZATION_ID);
    }

    protected static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    /** A domain no other test uses, valid for the domain pattern. */
    protected static String uniqueDomain() {
        return "t" + uniqueSuffix() + ".example";
    }

    /** An ACTIVE organization no other test uses. */
    protected Organization createOrganization() {
        return createOrganization(OrganizationStatus.ACTIVE);
    }

    protected Organization createOrganization(OrganizationStatus status) {
        return organizationRepository.saveAndFlush(Organization.builder()
                .name("Org " + uniqueSuffix())
                .status(status)
                .build());
    }

    /** An ACTIVE user with a random Keycloak id and email. */
    protected User createUser() {
        String suffix = uniqueSuffix();
        return createUser("kc-" + suffix, "user" + suffix + "@" + uniqueDomain());
    }

    /**
     * Gives the organization its Everyone group with a grant of every app, as the migration does for an
     * existing organization, so every member opens every app that the role allows.
     */
    protected void grantEveryAppToEveryone(Organization organization) {
        UUID groupId = jdbcTemplate.queryForObject("""
                INSERT INTO shrine.organization_groups (organization_id, name, type)
                VALUES (?, 'Everyone', 'EVERYONE'::shrine_organization_group_type_enum)
                RETURNING id
                """, UUID.class, organization.getId());
        jdbcTemplate.update("""
                INSERT INTO shrine.organization_app_grants (organization_id, app, group_id)
                SELECT ?, a.app, ?
                FROM (SELECT unnest(enum_range(NULL::shrine_app_grant_app_enum)) AS app) a
                """, organization.getId(), groupId);
    }

    protected User createUser(String keycloakId, String email) {
        return userRepository.saveAndFlush(User.builder()
                .keycloakId(keycloakId)
                .email(email)
                .status(UserStatus.ACTIVE)
                .build());
    }

    protected OrganizationMember createMember(
            Organization organization, User user, OrganizationMemberRole role, OrganizationMemberStatus status) {
        return organizationMemberRepository.saveAndFlush(OrganizationMember.builder()
                .organization(organization)
                .user(user)
                .role(role)
                .status(status)
                .build());
    }

    /** A user and an ACTIVE membership in one step; the user's email is on the given domain. */
    protected OrganizationMember createActiveMember(Organization organization, String domain, OrganizationMemberRole role) {
        String suffix = uniqueSuffix();
        User user = createUser("kc-" + suffix, "user" + suffix + "@" + domain);
        return createMember(organization, user, role, OrganizationMemberStatus.ACTIVE);
    }

    protected static RequestPostProcessor jwtOf(User user) {
        return jwtOf(user.getKeycloakId(), user.getEmail());
    }

    protected static RequestPostProcessor jwtOf(String keycloakId, String email) {
        return SecurityMockMvcRequestPostProcessors.jwt().jwt(jwt -> jwt
                .subject(keycloakId)
                .claim("email", email)
                .claim("email_verified", true));
    }

    protected long count(String sql, Object... args) {
        Long result = jdbcTemplate.queryForObject(sql, Long.class, args);
        return result == null ? 0L : result;
    }
}
