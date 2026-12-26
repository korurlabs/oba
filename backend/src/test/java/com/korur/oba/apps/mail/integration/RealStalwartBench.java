package com.korur.oba.apps.mail.integration;

// 1. Framework-level
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.RestClient;

// 2. Third-party
import org.awaitility.Awaitility;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

// 4. Internal
import com.korur.oba.apps.mail.dto.request.MailboxMessageQueryRequest;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.helper.MailChangeHelper;
import com.korur.oba.apps.mail.helper.MailComposeHelper;
import com.korur.oba.apps.mail.helper.MailContentReader;
import com.korur.oba.apps.mail.helper.MailHtmlFilter;
import com.korur.oba.apps.mail.helper.MailInvitationHelper;
import com.korur.oba.apps.mail.helper.MailInvitationMailHelper;
import com.korur.oba.apps.mail.helper.MailLocator;
import com.korur.oba.apps.mail.helper.MailSendHelper;
import com.korur.oba.apps.mail.helper.MailSendRegister;
import com.korur.oba.apps.mail.helper.MailSentHelper;
import com.korur.oba.apps.mail.helper.MailTransferLimiter;
import com.korur.oba.apps.mail.helper.MailUndoTokenHelper;
import com.korur.oba.apps.mail.helper.MailboxAccessHelper;
import com.korur.oba.apps.mail.mapper.MailboxEventMapper;
import com.korur.oba.apps.mail.mapper.MailboxMapper;
import com.korur.oba.apps.mail.mapper.MailboxMessageMapper;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.apps.mail.service.MailAccountService;
import com.korur.oba.apps.mail.service.impl.MailboxCalendarQueryServiceImpl;
import com.korur.oba.apps.mail.service.impl.MailboxChangeServiceImpl;
import com.korur.oba.apps.mail.service.impl.MailboxQueryServiceImpl;
import com.korur.oba.apps.mail.service.impl.MailboxWriteServiceImpl;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartCalendarClient;
import com.korur.oba.connect.stalwart.client.StalwartFileClient;
import com.korur.oba.connect.stalwart.client.StalwartJmapClient;
import com.korur.oba.connect.stalwart.client.StalwartMailClient;
import com.korur.oba.connect.stalwart.client.StalwartManagementClient;
import com.korur.oba.connect.stalwart.client.StalwartSubmissionClient;
import com.korur.oba.connect.stalwart.config.StalwartConfig;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;

import static org.mockito.Mockito.mock;

/**
 * The Mail app's own classes against a real mail server. Everything the clients send and get is written to
 * traffic.log beside the server's data, so a difference can be read word for word.
 */
final class RealStalwartBench {

    static final UUID ORGANIZATION = UUID.fromString("7b0a6f0e-3f0e-4a0e-9a55-1c1f1a6b2d01");

    final LoggingService loggingService = new LoggingService();
    final StalwartProperties properties = new StalwartProperties();
    final StalwartJmapClient jmapClient;
    final StalwartMailClient mailClient;
    final StalwartFileClient fileClient;
    final StalwartSubmissionClient submissionClient;
    final StalwartCalendarClient calendarClient;
    final StalwartManagementClient managementClient;
    /** Makes no account unless a test lets it. */
    final MailAccountService accountService = mock(MailAccountService.class);
    final MailboxAccessHelper accessHelper;
    final MailboxQueryServiceImpl queryService;
    final MailboxChangeServiceImpl changeService;
    final MailboxWriteServiceImpl writeService;
    final MailboxCalendarQueryServiceImpl calendarService;
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    final MailAccountProperties accountProperties = new MailAccountProperties();
    private final Path traffic;

    RealStalwartBench(RealStalwartServer server) {
        traffic = server.directory.resolve("traffic.log");
        properties.setInternalUrl(server.url());
        properties.setManagementApiKey(server.managementKey());
        StalwartConfig config = new StalwartConfig(loggingService);
        MailboxValidator validator = new MailboxValidator(loggingService);
        jmapClient = config.stalwartJmapClient(recording(), properties);
        mailClient = config.stalwartMailClient(jmapClient, JsonMapper.builder().build());
        fileClient = config.stalwartFileClient(recording(), properties);
        submissionClient = config.stalwartSubmissionClient(jmapClient, JsonMapper.builder().build());
        calendarClient = config.stalwartCalendarClient(jmapClient, JsonMapper.builder().build());
        managementClient = config.stalwartManagementClient(jmapClient, properties);
        accountProperties.setDomains(List.of(ORGANIZATION + ":" + RealStalwartServer.DOMAIN));
        accessHelper = new MailboxAccessHelper(properties, request, accountProperties, jmapClient, accountService,
                validator, loggingService);
        MailLocator locator = new MailLocator(validator, mailClient, loggingService);
        MailInvitationHelper invitationHelper = new MailInvitationHelper(validator, calendarClient, loggingService);
        MailUndoTokenHelper undoTokenHelper = new MailUndoTokenHelper(JsonMapper.builder().build(), loggingService);
        MailChangeHelper changeHelper = new MailChangeHelper(validator, mailClient,
                config.stalwartMailWriteClient(jmapClient), locator, loggingService);
        queryService = new MailboxQueryServiceImpl(accessHelper, locator,
                new MailContentReader(new MailHtmlFilter(loggingService), loggingService), invitationHelper, validator,
                new MailboxMapper(), new MailboxMessageMapper(), mailClient, fileClient, loggingService);
        changeService = new MailboxChangeServiceImpl(accessHelper, locator, changeHelper, invitationHelper,
                undoTokenHelper, submissionClient, validator, new MailboxMapper(), loggingService);
        MailTransferLimiter transferLimiter = new MailTransferLimiter(validator, loggingService);
        MailSentHelper sentHelper = new MailSentHelper(changeHelper, validator, submissionClient, loggingService,
                Clock.systemUTC());
        writeService = new MailboxWriteServiceImpl(accessHelper, locator, changeHelper,
                new MailComposeHelper(submissionClient, validator, loggingService),
                new MailSendHelper(new MailSendRegister(loggingService, Clock.systemUTC()), sentHelper,
                        transferLimiter, validator, submissionClient, loggingService),
                transferLimiter, undoTokenHelper, validator, new MailboxMapper(), mailClient, submissionClient,
                fileClient, loggingService);
        calendarService = new MailboxCalendarQueryServiceImpl(accessHelper,
                new MailInvitationMailHelper(mailClient, calendarClient, loggingService), validator,
                new MailboxEventMapper(), calendarClient, loggingService);
    }

    /** Signs a member of the organization in to the app, with this access token and the mailbox it names. */
    void signIn(String token, String email, String mailbox) {
        Jwt.Builder jwt = Jwt.withTokenValue(token).header("alg", "RS256").subject("subject");
        if (mailbox != null) {
            jwt.claim("mail_address", mailbox);
        }
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt.build()));
        request.setAttribute(SecurityConstant.REQUEST_ATTRIBUTE_ORGANIZATION_MEMBER, OrganizationMember.builder()
                .user(User.builder().email(email).build())
                .organization(Organization.builder().id(ORGANIZATION).build()).build());
    }

    /** The newest mails of a view. */
    List<MailboxMessageSummaryResponse> list(MailboxView view, String search) {
        MailboxMessageQueryRequest query = new MailboxMessageQueryRequest();
        query.setView(view);
        query.setSearch(search);
        query.setLimit(100);
        return queryService.listMail(query).items();
    }

    /** Asks again until the server has done what it does in its own time, such as delivering a mail. */
    static void waitFor(String what, BooleanSupplier isDone) {
        // In this thread, because only this one knows who is signed in
        Awaitility.await(what).pollInSameThread().pollInterval(Duration.ofMillis(200)).atMost(Duration.ofSeconds(30))
                .until(isDone::getAsBoolean);
    }

    /** Lets time pass, for what has to stay as it is: a mail that must not arrive cannot be waited for. */
    static void pause(long millis) {
        Awaitility.await().pollInSameThread().pollDelay(Duration.ofMillis(millis))
                .atMost(Duration.ofMillis(millis).plusSeconds(10)).until(() -> true);
    }

    private RestClient.Builder recording() {
        // The client sets its own request factory, so the record is taken by an interceptor
        return RestClient.builder().requestInterceptor((request, body, execution) -> {
                String sent = shorten(body);
                if (request.getURI().getPath().startsWith("/jmap/upload/")) {
                    sent = body.length + " bytes";
                }
                record("> " + request.getMethod() + " " + request.getURI().getPath() + " " + sent);
                ClientHttpResponse response = execution.execute(request, body);
                if (request.getURI().getPath().startsWith("/jmap/download/")) {
                    record("< " + response.getStatusCode().value());
                    return response;
                }
                ClientHttpResponse kept = new KeptResponse(response);
                record("< " + kept.getStatusCode().value() + " " + shorten(StreamUtils.copyToByteArray(
                        kept.getBody())));
                return kept;
            });
    }

    private String shorten(byte[] body) {
        String text = new String(body, StandardCharsets.UTF_8);
        if (text.length() > 4000) {
            return text.substring(0, 4000) + "...";
        }
        return text;
    }

    private void record(String line) throws IOException {
        Files.writeString(traffic, line + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
}
