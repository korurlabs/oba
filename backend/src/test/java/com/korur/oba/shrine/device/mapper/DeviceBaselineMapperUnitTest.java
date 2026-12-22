package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.connect.notification.constant.NotificationConstant;
import com.korur.oba.connect.notification.dto.EmailRequest;
import com.korur.oba.connect.notification.enums.EmailTemplateType;
import com.korur.oba.connect.notification.utils.EmailResourceManager;
import com.korur.oba.connect.notification.utils.EmailTemplateProcessor;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.request.DeviceBaselineUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceBaselineResponse;
import com.korur.oba.shrine.device.entity.DeviceBaseline;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Pins what the device baseline mapper builds: the effective baseline, the admin API response, the audit values
 * and the OWNER email of a change, and the row a change writes.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mapping the device baseline")
class DeviceBaselineMapperUnitTest {

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private LoggingService loggingService;

    private DeviceBaselineMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new DeviceBaselineMapper(userQueryService, loggingService);
    }

    @Nested
    @DisplayName("Building the effective baseline from the organization's row")
    class ToEntry {

        @Test
        @DisplayName("Every field comes from the row, which is not the defaults")
        void row_givesEveryField() {
            // Arrange: an organization's own baseline.
            DeviceBaseline row = DeviceBaseline.builder()
                    .organizationId(UUID.randomUUID())
                    .fileVaultRequired(true)
                    .firewallEnabled(false)
                    .screenLockSeconds(120)
                    .minimumPasswordLength(20)
                    .updateDeadlineDays(3)
                    .minimumMacosVersion("15.0.1")
                    .build();

            // Act: the row is mapped.
            DeviceBaselineEntry baseline = mapper.toEntry(row);

            // Assert: the entry repeats the row.
            assertThat(baseline).isEqualTo(new DeviceBaselineEntry(true, false, 120, 20, 3, "15.0.1", false));
        }
    }

    @Nested
    @DisplayName("Building the defaults")
    class ToDefaultEntry {

        @Test
        @DisplayName("The defaults are a safe fleet and say that they are the defaults")
        void defaults_areSafe() {
            // Act: the defaults are built.
            DeviceBaselineEntry baseline = mapper.toDefaultEntry();

            // Assert: FileVault and firewall on, five minutes, twelve characters, two weeks, macOS 14.
            assertThat(baseline).isEqualTo(new DeviceBaselineEntry(true, true, 300, 12, 14, "14.0", true));
        }
    }

    @Nested
    @DisplayName("Building the Policy tab answer from the organization's row")
    class ToResponse {

        @Test
        @DisplayName("The answer repeats every setting, who changed it last by name and when")
        void row_givesEveryField() {
            // Arrange: an organization's own baseline, last changed by one of its OWNERs, found with deleted people.
            UUID organizationId = UUID.randomUUID();
            UUID editorId = UUID.randomUUID();
            Instant changedAt = Instant.parse("2026-12-22T09:30:00Z");
            DeviceBaseline row = DeviceBaseline.builder()
                    .organizationId(organizationId)
                    .fileVaultRequired(false)
                    .firewallEnabled(true)
                    .screenLockSeconds(900)
                    .minimumPasswordLength(8)
                    .updateDeadlineDays(30)
                    .minimumMacosVersion("13.6")
                    .updatedByUserId(editorId)
                    .updatedAt(changedAt)
                    .version(4L)
                    .build();

            User editor = User.builder().id(editorId)
                    .profile(UserProfile.builder().firstName("Ayse").lastName("Yilmaz").build()).build();
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(editorId)))
                    .thenReturn(List.of(editor));

            // Act: the row is mapped.
            DeviceBaselineResponse baseline = mapper.toResponse(row);

            // Assert: every field is carried over, the editor's id and name, the change time and the version included.
            assertThat(baseline).isEqualTo(new DeviceBaselineResponse(false, true, 900, 8, 30, "13.6", changedAt,
                    editorId, "Ayse", "Yilmaz", 4L));
        }

        @Test
        @DisplayName("A row without a recorded editor looks nobody up and names nobody")
        void rowWithoutEditor_looksNobodyUp() {
            // Arrange: an organization's own baseline with no editor recorded.
            Instant changedAt = Instant.parse("2026-12-22T09:30:00Z");
            DeviceBaseline row = DeviceBaseline.builder()
                    .organizationId(UUID.randomUUID())
                    .fileVaultRequired(true)
                    .firewallEnabled(true)
                    .screenLockSeconds(300)
                    .minimumPasswordLength(12)
                    .updateDeadlineDays(14)
                    .minimumMacosVersion("14.0")
                    .updatedAt(changedAt)
                    .build();

            // Act: the row is mapped.
            DeviceBaselineResponse baseline = mapper.toResponse(row);

            // Assert: the editor fields stay null and no user is read.
            assertThat(baseline).isEqualTo(
                    new DeviceBaselineResponse(true, true, 300, 12, 14, "14.0", changedAt, null, null, null, 1L));
            verifyNoInteractions(userQueryService);
        }

        @Test
        @DisplayName("An editor who cannot be found keeps the id with null names")
        void editorNotFound_keepsIdWithoutNames() {
            // Arrange: an organization's own baseline whose recorded editor the user lookup does not return.
            UUID organizationId = UUID.randomUUID();
            UUID editorId = UUID.randomUUID();
            Instant changedAt = Instant.parse("2026-12-22T09:30:00Z");
            DeviceBaseline row = DeviceBaseline.builder()
                    .organizationId(organizationId)
                    .fileVaultRequired(true)
                    .firewallEnabled(true)
                    .screenLockSeconds(300)
                    .minimumPasswordLength(12)
                    .updateDeadlineDays(14)
                    .minimumMacosVersion("14.0")
                    .updatedByUserId(editorId)
                    .updatedAt(changedAt)
                    .build();
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(editorId)))
                    .thenReturn(List.of());

            // Act: the row is mapped.
            DeviceBaselineResponse baseline = mapper.toResponse(row);

            // Assert: the editor id is kept and both names are null.
            assertThat(baseline).isEqualTo(
                    new DeviceBaselineResponse(true, true, 300, 12, 14, "14.0", changedAt, editorId, null, null, 1L));
        }
    }

    @Nested
    @DisplayName("Building the Policy tab answer from the defaults")
    class ToDefaultResponse {

        @Test
        @DisplayName("The defaults have no change time and no editor")
        void defaults_haveNoEditor() {
            // Act: the defaults are mapped.
            DeviceBaselineResponse baseline = mapper.toDefaultResponse();

            // Assert: the default settings, with the change time and the editor null and version 0, which a first
            // change sends back.
            assertThat(baseline).isEqualTo(
                    new DeviceBaselineResponse(true, true, 300, 12, 14, "14.0", null, null, null, null, 0L));
        }
    }

    @Nested
    @DisplayName("Building the audit values of the baseline before a change")
    class ToAuditValues {

        @Test
        @DisplayName("The old values name all six settings, so the trail shows what the change replaced")
        void entry_namesEverySetting() {
            // Act: the defaults are mapped as the baseline before.
            Map<String, Object> values = mapper.toAuditValues(
                    new DeviceBaselineEntry(true, true, 300, 12, 14, "14.0", true));

            // Assert: the six settings, in a fixed order.
            assertThat(values).containsExactly(Map.entry("fileVaultRequired", true),
                    Map.entry("firewallEnabled", true), Map.entry("screenLockSeconds", 300),
                    Map.entry("minimumPasswordLength", 12), Map.entry("updateDeadlineDays", 14),
                    Map.entry("minimumMacosVersion", "14.0"));
        }
    }

    @Nested
    @DisplayName("Building the audit values of the requested baseline")
    class ToRequestedAuditValues {

        @Test
        @DisplayName("The new values name all six requested settings")
        void request_namesEverySetting() {
            // Act: a request is mapped as the baseline after.
            Map<String, Object> values = mapper.toRequestedAuditValues(
                    new DeviceBaselineUpdateRequest(false, false, 60, 64, 1, "15.1", 0L));

            // Assert: the six settings, in a fixed order.
            assertThat(values).containsExactly(Map.entry("fileVaultRequired", false),
                    Map.entry("firewallEnabled", false), Map.entry("screenLockSeconds", 60),
                    Map.entry("minimumPasswordLength", 64), Map.entry("updateDeadlineDays", 1),
                    Map.entry("minimumMacosVersion", "15.1"));
        }
    }

    @Nested
    @DisplayName("Building the email of a baseline change to one OWNER")
    class ToBaselineChangedEmail {

        @Test
        @DisplayName("The email goes to the one OWNER through the notification outbox and names who changed it")
        void change_emailsTheOwner() {
            // Arrange: the OWNER who changed the baseline.
            User actor = User.builder().email("owner@example.com").build();

            // Act: the email to another OWNER is built.
            OutboxCreateDTO email = mapper.toBaselineChangedEmail("second-owner@example.com", actor);

            // Assert: the owner email event of the baseline change template.
            EmailRequest emailRequest = (EmailRequest) email.payload();
            assertThat(email.outboxEventType()).isEqualTo(OutboxEventType.ULAK_DEVICE_OWNER_EMAIL);
            assertThat(email.connectOutboxSystem()).isEqualTo(ConnectOutboxSystem.NOTIFICATION);
            assertThat(emailRequest.recipients()).isEqualTo(List.of("second-owner@example.com"));
            assertThat(emailRequest.emailTemplateType()).isEqualTo(EmailTemplateType.DEVICE_BASELINE_CHANGED);
            assertThat(emailRequest.variables()).isEqualTo(Map.of("changedBy", "owner@example.com"));
        }

        @Test
        @DisplayName("The template renders through the email processor and every variable it reads is passed")
        void template_rendersEveryVariable() throws Exception {
            // Arrange: the email variables, rendered the way the notification service renders them.
            User actor = User.builder().email("changer@example.com").build();
            EmailRequest emailRequest = (EmailRequest) mapper.toBaselineChangedEmail("second-owner@example.com",
                    actor).payload();
            EmailResourceManager resourceManager = mock(EmailResourceManager.class);
            when(resourceManager.getLogo()).thenReturn("bG9nbw==");
            when(resourceManager.getCss()).thenReturn("");
            EmailTemplateProcessor processor = new EmailTemplateProcessor(aTemplateEngine(), resourceManager,
                    Clock.fixed(Instant.parse("2026-12-22T09:30:00Z"), ZoneOffset.UTC));
            String templateName = emailRequest.emailTemplateType().getTemplateName();

            // Act: the template is rendered.
            String html = processor.process(templateName, emailRequest.variables());

            // Assert: the editor is named instead of the sample text, the minimum macOS version is listed with the
            // other settings and as what decides the macOS release to install, and every variable the template reads is
            // either passed by the mapper or added by the processor, so none renders empty.
            assertThat(html).contains("Device baseline changed")
                    .contains("the minimum macOS version")
                    .contains("major version decides which macOS release the Macs must install by the update deadline")
                    .contains("<strong>changer@example.com</strong>")
                    .doesNotContain("owner@example.com</strong>");
            Set<String> passedVariables = new HashSet<>(emailRequest.variables().keySet());
            passedVariables.add(NotificationConstant.SENSEY_LOGO_VARIABLE);
            passedVariables.add(NotificationConstant.COMMON_CSS_VARIABLE);
            passedVariables.add(NotificationConstant.TIMESTAMP_VARIABLE);
            assertThat(readTemplateVariables(templateName)).isNotEmpty().isSubsetOf(passedVariables);
        }

        // The engine Spring Boot builds for the notification service: Spring EL over classpath:/templates/*.html.
        private SpringTemplateEngine aTemplateEngine() {
            ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
            resolver.setPrefix("templates/");
            resolver.setSuffix(".html");
            resolver.setTemplateMode(TemplateMode.HTML);
            resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());
            SpringTemplateEngine engine = new SpringTemplateEngine();
            engine.setTemplateResolver(resolver);
            return engine;
        }

        // Every ${name} the template reads.
        private Set<String> readTemplateVariables(String templateName) throws Exception {
            String template;
            try (InputStream stream = getClass().getClassLoader()
                    .getResourceAsStream("templates/" + templateName + ".html")) {
                template = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            }
            Set<String> variables = new HashSet<>();
            Matcher matcher = Pattern.compile("\\$\\{([A-Za-z0-9]+)}").matcher(template);
            while (matcher.find()) {
                variables.add(matcher.group(1));
            }
            return variables;
        }
    }

    @Nested
    @DisplayName("Building the organization's first row from a change")
    class ToEntity {

        @Test
        @DisplayName("The new row carries the organization, all six requested settings and version 1")
        void request_fillsEveryField() {
            // Arrange: a request with every setting away from the defaults.
            UUID organizationId = UUID.randomUUID();
            DeviceBaselineUpdateRequest request = new DeviceBaselineUpdateRequest(false, false, 60, 64, 1, "15.1",
                    0L);

            // Act: the request is mapped to the organization's new row.
            DeviceBaseline baseline = mapper.toEntity(organizationId, request);

            // Assert: every field of the request, the organization, version 1, and no editor before the service
            // sets one.
            assertThat(baseline.getOrganizationId()).isEqualTo(organizationId);
            assertThat(baseline.isFileVaultRequired()).isFalse();
            assertThat(baseline.isFirewallEnabled()).isFalse();
            assertThat(baseline.getScreenLockSeconds()).isEqualTo(60);
            assertThat(baseline.getMinimumPasswordLength()).isEqualTo(64);
            assertThat(baseline.getUpdateDeadlineDays()).isEqualTo(1);
            assertThat(baseline.getMinimumMacosVersion()).isEqualTo("15.1");
            assertThat(baseline.getVersion()).isEqualTo(1L);
            assertThat(baseline.getId()).isNull();
            assertThat(baseline.getUpdatedByUserId()).isNull();
        }
    }

    @Nested
    @DisplayName("Overwriting the organization's row with a change")
    class UpdateEntity {

        @Test
        @DisplayName("Every requested setting replaces the stored one; id, organization, editor and version stay")
        void request_overwritesEverySetting() {
            // Arrange: a stored row and a request that differs in every setting.
            UUID baselineId = UUID.randomUUID();
            UUID organizationId = UUID.randomUUID();
            UUID editorId = UUID.randomUUID();
            DeviceBaseline baseline = DeviceBaseline.builder()
                    .id(baselineId)
                    .organizationId(organizationId)
                    .fileVaultRequired(true)
                    .firewallEnabled(true)
                    .screenLockSeconds(300)
                    .minimumPasswordLength(12)
                    .updateDeadlineDays(14)
                    .minimumMacosVersion("14.0")
                    .updatedByUserId(editorId)
                    .version(5L)
                    .build();
            DeviceBaselineUpdateRequest request = new DeviceBaselineUpdateRequest(false, false, 3600, 8, 30, "15.1.2",
                    5L);

            // Act: the request is applied to the row.
            mapper.updateEntity(baseline, request);

            // Assert: the six settings come from the request; the version is left to Hibernate.
            assertThat(baseline.isFileVaultRequired()).isFalse();
            assertThat(baseline.isFirewallEnabled()).isFalse();
            assertThat(baseline.getScreenLockSeconds()).isEqualTo(3600);
            assertThat(baseline.getMinimumPasswordLength()).isEqualTo(8);
            assertThat(baseline.getUpdateDeadlineDays()).isEqualTo(30);
            assertThat(baseline.getMinimumMacosVersion()).isEqualTo("15.1.2");
            assertThat(baseline.getId()).isEqualTo(baselineId);
            assertThat(baseline.getOrganizationId()).isEqualTo(organizationId);
            assertThat(baseline.getUpdatedByUserId()).isEqualTo(editorId);
            assertThat(baseline.getVersion()).isEqualTo(5L);
        }
    }
}
