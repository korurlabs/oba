package com.korur.oba.apps.mail.mock_data;

// 1. Framework-level
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.client.RestClient;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.request.MailboxMessageQueryRequest;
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
import com.korur.oba.connect.stalwart.client.StalwartSubmissionClient;
import com.korur.oba.connect.stalwart.config.StalwartConfig;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.support.StalwartServerStub;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;

/**
 * The Mail app's own classes around the real JMAP client and a stub mail server, for tests that follow a request
 * from the signed-in user to the wire. Ayla has her own mailbox and the shared info; Berk has only his own.
 */
public final class MailTestBench implements AutoCloseable {

    public static final String AYLA = "token-of-ayla";
    public static final String BERK = "token-of-berk";
    public static final String AYLA_ACCOUNT = "acc-ayla";
    public static final String INFO_ACCOUNT = "acc-info";

    /** The folders a new mailbox has, with some mail in them. */
    public static final String FOLDERS = """
            {"list":[
              {"id":"f-inbox","role":"inbox","totalEmails":9,"unreadEmails":4},
              {"id":"f-drafts","role":"drafts","totalEmails":2,"unreadEmails":0},
              {"id":"f-sent","role":"sent","totalEmails":7,"unreadEmails":0},
              {"id":"f-junk","role":"junk","totalEmails":3,"unreadEmails":3},
              {"id":"f-trash","role":"trash","totalEmails":5,"unreadEmails":0}]}""";

    /** A mail in the inbox that brings an invitation. */
    public static final String INVITING_MAIL = """
            {"list":[{"id":"m1","mailboxIds":{"f-inbox":true},"subject":"Planning","attachments":[
              {"partId":"2","blobId":"b-ics","type":"text/calendar","size":900}]}]}""";

    /** The addresses Ayla may send from: her own and that of the group she is in. */
    public static final String IDENTITIES = """
            {"list":[
              {"id":"i-own","name":"Ayla Demir","email":"ayla@example.test"},
              {"id":"i-info","name":"Ayla Demir","email":"info@example.test"}]}""";

    public static final UUID ORGANIZATION = UUID.fromString("7b0a6f0e-3f0e-4a0e-9a55-1c1f1a6b2d01");

    public final MockHttpServletRequest request = new MockHttpServletRequest();
    public final MailAccountProperties accountProperties = new MailAccountProperties();
    /** Oba's clock, which stands still. */
    public final Clock clock = Clock.fixed(Instant.parse("2026-12-24T10:00:00Z"), ZoneOffset.UTC);
    public final StalwartServerStub stalwart;
    /** Logs as usual, and a test can ask what was logged. */
    public final LoggingService loggingService = spy(new LoggingService());
    public final StalwartProperties properties = new StalwartProperties();
    public final StalwartJmapClient jmapClient;
    public final StalwartMailClient mailClient;
    public final StalwartCalendarClient calendarClient;
    public final StalwartFileClient fileClient;
    public final MailboxValidator validator = new MailboxValidator(loggingService);
    /** Makes no account unless a test lets it. */
    public final MailAccountService accountService = mock(MailAccountService.class);
    public final MailboxAccessHelper accessHelper;
    public final MailLocator mailLocator;
    public final MailInvitationHelper invitationHelper;
    public final MailboxCalendarQueryServiceImpl calendarService;
    public final MailUndoTokenHelper undoTokenHelper;
    public final MailChangeHelper changeHelper;
    public final MailboxChangeServiceImpl changeService;
    public final StalwartSubmissionClient submissionClient;
    public final MailboxWriteServiceImpl writeService;
    public final MailSentHelper sentHelper;
    public final MailSendHelper sendHelper;
    /** Gives turns as usual, and a test can make it refuse one. */
    public final MailTransferLimiter transferLimiter;
    public final MailboxQueryServiceImpl queryService;

    public MailTestBench() throws IOException {
        stalwart = new StalwartServerStub();
        stalwart.allow(AYLA, Map.entry(AYLA_ACCOUNT, "ayla@example.test"),
                Map.of(INFO_ACCOUNT, "info@example.test", "acc-foreign", "sales@other.test"));
        stalwart.allow(BERK, Map.entry("acc-berk", "berk@example.test"), Map.of());
        stalwart.answerMethod("Mailbox/get", FOLDERS);
        stalwart.answerMethod("Identity/get", IDENTITIES);
        stalwart.answerMethod("Email/query", "{\"ids\":[]}");
        stalwart.answerMethod("Email/get", "{\"list\":[]}");
        stalwart.answerMethod("EmailSubmission/query", "{\"ids\":[]}");
        stalwart.answerMethod("EmailSubmission/get", "{\"list\":[]}");
        properties.setInternalUrl(stalwart.url());
        StalwartConfig config = new StalwartConfig(loggingService);
        jmapClient = config.stalwartJmapClient(RestClient.builder(), properties);
        mailClient = config.stalwartMailClient(jmapClient, JsonMapper.builder().build());
        accessHelper = new MailboxAccessHelper(properties, request, accountProperties, jmapClient, accountService,
                validator, loggingService);
        fileClient = config.stalwartFileClient(RestClient.builder(), properties);
        mailLocator = new MailLocator(validator, mailClient, loggingService);
        calendarClient = config.stalwartCalendarClient(jmapClient, JsonMapper.builder().build());
        invitationHelper = new MailInvitationHelper(validator, calendarClient, loggingService);
        calendarService = new MailboxCalendarQueryServiceImpl(accessHelper,
                new MailInvitationMailHelper(mailClient, calendarClient, loggingService), validator,
                new MailboxEventMapper(), calendarClient, loggingService);
        queryService = new MailboxQueryServiceImpl(accessHelper, mailLocator,
                new MailContentReader(new MailHtmlFilter(loggingService), loggingService), invitationHelper, validator,
                new MailboxMapper(), new MailboxMessageMapper(), mailClient, fileClient, loggingService);
        undoTokenHelper = new MailUndoTokenHelper(JsonMapper.builder().build(), loggingService);
        changeHelper = new MailChangeHelper(validator, mailClient, config.stalwartMailWriteClient(jmapClient),
                mailLocator, loggingService);
        submissionClient = config.stalwartSubmissionClient(jmapClient, JsonMapper.builder().build());
        changeService = new MailboxChangeServiceImpl(accessHelper, mailLocator, changeHelper, invitationHelper,
                undoTokenHelper, submissionClient, validator, new MailboxMapper(), loggingService);
        sentHelper = new MailSentHelper(changeHelper, validator, submissionClient, loggingService, clock);
        transferLimiter = spy(new MailTransferLimiter(validator, loggingService));
        sendHelper = new MailSendHelper(new MailSendRegister(loggingService, clock), sentHelper, transferLimiter,
                validator, submissionClient, loggingService);
        writeService = new MailboxWriteServiceImpl(accessHelper, mailLocator, changeHelper,
                new MailComposeHelper(submissionClient, validator, loggingService), sendHelper, transferLimiter,
                undoTokenHelper, validator, new MailboxMapper(), mailClient, submissionClient, fileClient,
                loggingService);
        accountProperties.setDomains(List.of(ORGANIZATION + ":example.test"));
        signIn(AYLA);
    }

    /** Signs a user in with the access token Keycloak gave them. */
    public void signIn(String token) {
        String address = "ayla@example.test";
        if (BERK.equals(token)) {
            address = "berk@example.test";
        }
        signIn(token, address, ORGANIZATION, address);
    }

    /** Signs a member in with a token that names a mailbox, or none. */
    public void signIn(String token, String email, UUID organizationId, String mailbox) {
        Jwt.Builder jwt = Jwt.withTokenValue(token).header("alg", "none").subject("subject").claim("email", email);
        if (mailbox != null) {
            jwt.claim("mail_address", mailbox);
        }
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt.build()));
        request.setAttribute(SecurityConstant.REQUEST_ATTRIBUTE_ORGANIZATION_MEMBER, OrganizationMember.builder()
                .user(User.builder().email(email).build())
                .organization(Organization.builder().id(organizationId).build()).build());
    }

    /** Asks for the newest mails of a view. */
    public MailboxMessageQueryRequest query(MailboxView view, String search, int limit) {
        MailboxMessageQueryRequest request = new MailboxMessageQueryRequest();
        request.setView(view);
        request.setSearch(search);
        request.setLimit(limit);
        return request;
    }

    /** Asks for the mails of a view that come after a given one. */
    public MailboxMessageQueryRequest query(MailboxView view, String search, String before, int limit) {
        MailboxMessageQueryRequest request = query(view, search, limit);
        request.setBefore(before);
        return request;
    }

    /** An event of Ayla and Berk on the morning of a day, as the mail server writes it. */
    public static String event(String id, String day, String answer, String more) {
        return """
                {"id":"%s","uid":"uid-%s","title":"Planning","utcStart":"%sT08:00:00Z","utcEnd":"%sT09:00:00Z",
                 "start":"%sT09:00:00","duration":"PT1H","timeZone":"Europe/Amsterdam","method":"request",
                 "participants":{"p/1":{"name":"Berk","calendarAddress":"mailto:berk@example.test",
                 "roles":{"owner":true}},
                 "p/2":{"calendarAddress":"MAILTO:Ayla@example.test","participationStatus":"%s",
                 "roles":{"attendee":true}}}%s}""".formatted(id, id, day, day, day, answer, more);
    }

    /** What the mail server answers for a calendar file that holds an event. */
    public static String parsed(String event) {
        return "{\"parsed\":{\"b-ics\":" + event + "}}";
    }

    /** What the mail server answers for a list of events. */
    public static String listed(String... events) {
        return "{\"list\":[" + String.join(",", events) + "]}";
    }

    @Override
    public void close() {
        SecurityContextHolder.clearContext();
        stalwart.close();
    }
}
