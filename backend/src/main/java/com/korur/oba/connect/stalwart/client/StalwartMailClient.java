package com.korur.oba.connect.stalwart.client;

// 2. Third-party
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.constant.StalwartMailConstant;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailFilter;
import com.korur.oba.connect.stalwart.dto.StalwartEmailText;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;
import com.korur.oba.connect.stalwart.dto.StalwartMethodAnswers;
import com.korur.oba.connect.stalwart.dto.StalwartMethodCall;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.client.StalwartMailClientLogConstant.*;

/**
 * Reads mail on the Stalwart server with the JMAP mail methods. Every method takes the signed-in user's own token
 * and the mailbox to work in.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public class StalwartMailClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(StalwartMailClient.class);

    private static final String ACCOUNT_ID = "accountId";
    private static final String PROPERTIES = "properties";

    private final StalwartJmapClient jmapClient;
    private final ObjectMapper objectMapper;
    private final LoggingService loggingService;

    /**
     * Creates the client.
     *
     * @param jmapClient     sends the methods
     * @param objectMapper   reads their answers
     * @param loggingService the logging service
     */
    public StalwartMailClient(StalwartJmapClient jmapClient, ObjectMapper objectMapper,
                              LoggingService loggingService) {
        this.jmapClient = jmapClient;
        this.objectMapper = objectMapper;
        this.loggingService = loggingService;
    }

    /**
     * Lists the folders of a mailbox with their numbers.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the mailbox
     * @return its folders
     */
    public List<StalwartMailbox> listMailboxes(String accessToken, String accountId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FOLDERS_LISTING, accountId);
        // Ask for every folder, with what Oba reads of it
        StalwartMethodCall listFolders = new StalwartMethodCall("Mailbox/get", Map.of(ACCOUNT_ID, accountId,
                PROPERTIES, StalwartMailConstant.MAILBOX_PROPERTIES), "folders");
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_MAIL,
                List.of(listFolders));
        // The answer as Oba reads it
        List<StalwartMailbox> folders = selectMailboxes(answers.find("folders"));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FOLDERS_LISTED, folders.size(), accountId);
        return folders;
    }

    /**
     * Lists the mails of a folder from the newest on, or those after a given one, without their text.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the mailbox
     * @param filter      the folder, and which of its mails
     * @param olderThanId the mail the list goes on after, or null to start at the newest
     * @param limit       the most mails to return
     * @return the mails, newest first
     * @throws NotFoundException when the list no longer has the mail it should go on after
     */
    public List<StalwartEmail> listEmails(String accessToken, String accountId, StalwartEmailFilter filter,
                                          String olderThanId, int limit) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAILS_LISTING, filter.mailboxId(), accountId);
        // Find the newest mails of the folder that match
        StalwartMethodCall findNewest = new StalwartMethodCall("Email/query",
                buildQuery(accountId, buildFilter(filter), olderThanId, limit), "newest");
        // Read them in the same request, by the ids just found
        StalwartMethodCall readFound = new StalwartMethodCall("Email/get", Map.of(ACCOUNT_ID, accountId,
                "#ids", Map.of("resultOf", "newest", "name", "Email/query", "path", "/ids"),
                PROPERTIES, StalwartMailConstant.SUMMARY_PROPERTIES), "mails");
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_MAIL,
                List.of(findNewest, readFound));
        // The server returns the mails in any order, so they are put in the order they were found
        List<StalwartEmail> emails = selectEmails(answers.find("newest").path("ids"), answers.find("mails"));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAILS_LISTED, emails.size(), accountId);
        return emails;
    }

    /**
     * Finds the newest mails whose subject has the words of one of these, with their files. The words can be in
     * another order or among others, so look at what a mail holds before relying on it.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the mailbox
     * @param subjects    the subjects, at least one
     * @param limit       the most mails to return
     * @return the mails with their id and files only, newest first
     */
    public List<StalwartEmail> findEmailsBySubject(String accessToken, String accountId, Collection<String> subjects,
                                                   int limit) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SUBJECTS_FINDING, subjects.size(), accountId);
        List<Map<String, Object>> conditions = new ArrayList<>();
        for (String subject : subjects) {
            conditions.add(Map.of("subject", subject));
        }
        StalwartMethodCall findNewest = new StalwartMethodCall("Email/query",
                buildQuery(accountId, Map.of("operator", "OR", "conditions", conditions), null, limit), "newest");
        StalwartMethodCall readFound = new StalwartMethodCall("Email/get", Map.of(ACCOUNT_ID, accountId,
                "#ids", Map.of("resultOf", "newest", "name", "Email/query", "path", "/ids"),
                PROPERTIES, StalwartMailConstant.FILE_PROPERTIES,
                "bodyProperties", StalwartMailConstant.PART_PROPERTIES), "mails");
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_MAIL,
                List.of(findNewest, readFound));
        List<StalwartEmail> emails = selectEmails(answers.find("newest").path("ids"), answers.find("mails"));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SUBJECTS_FOUND, emails.size(), accountId);
        return emails;
    }

    /**
     * Reads one mail without its text. It names the parts of the text with their sizes, so that a caller can decide
     * whether to read them.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the mailbox
     * @param emailId     the mail
     * @return the mail, or empty when the mailbox has no such mail
     */
    public Optional<StalwartEmail> findEmail(String accessToken, String accountId, String emailId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_READING, emailId, accountId);
        StalwartMethodCall readMail = new StalwartMethodCall("Email/get", Map.of(ACCOUNT_ID, accountId,
                "ids", List.of(emailId),
                PROPERTIES, StalwartMailConstant.DETAIL_PROPERTIES,
                "bodyProperties", StalwartMailConstant.PART_PROPERTIES), "mail");
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_MAIL,
                List.of(readMail));
        // A mail that is not there leaves the list empty
        Optional<StalwartEmail> email = findFirstEmail(answers.find("mail"));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_READ, emailId, email.isPresent());
        return email;
    }

    /**
     * Reads the text of a mail. The server cuts each part and not the mail, and a mail can have any number of parts:
     * add up their sizes before calling this.
     *
     * @param accessToken  the signed-in user's own access token
     * @param accountId    the mailbox
     * @param emailId      the mail
     * @param maxPartBytes the size each part of the text is cut at
     * @return the text of each part, by part id; none when the mailbox has no such mail
     */
    public Map<String, StalwartEmailText> readTexts(String accessToken, String accountId, String emailId,
                                                    int maxPartBytes) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, TEXTS_READING, emailId, accountId);
        StalwartMethodCall readTexts = new StalwartMethodCall("Email/get", Map.of(ACCOUNT_ID, accountId,
                "ids", List.of(emailId),
                PROPERTIES, StalwartMailConstant.TEXT_PROPERTIES,
                "fetchTextBodyValues", true,
                "fetchHTMLBodyValues", true,
                "maxBodyValueBytes", maxPartBytes), "texts");
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_MAIL,
                List.of(readTexts));
        // Each part by the id the mail names it with
        Map<String, StalwartEmailText> texts = selectTexts(answers.find("texts"));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, TEXTS_READ, emailId, texts.size());
        return texts;
    }

    private Map<String, StalwartEmailText> selectTexts(JsonNode answer) {
        Map<String, StalwartEmailText> texts = new HashMap<>();
        for (Map.Entry<String, JsonNode> text : answer.path("list").path(0).path("bodyValues").properties()) {
            texts.put(text.getKey(), objectMapper.treeToValue(text.getValue(), StalwartEmailText.class));
        }
        return texts;
    }

    private List<StalwartMailbox> selectMailboxes(JsonNode answer) {
        List<StalwartMailbox> folders = new ArrayList<>();
        for (JsonNode folder : answer.path("list")) {
            folders.add(objectMapper.treeToValue(folder, StalwartMailbox.class));
        }
        return folders;
    }

    private Map<String, Object> buildQuery(String accountId, Map<String, Object> filter, String olderThanId,
                                           int limit) {
        Map<String, Object> query = new HashMap<>();
        query.put(ACCOUNT_ID, accountId);
        query.put("filter", filter);
        query.put("sort", List.of(Map.of("property", "receivedAt", "isAscending", false)));
        query.put("limit", limit);
        if (olderThanId != null) {
            // Counted from that mail and not from the top, so mail that arrives meanwhile shifts nothing
            query.put("anchor", olderThanId);
            query.put("anchorOffset", 1);
        }
        return query;
    }

    private Map<String, Object> buildFilter(StalwartEmailFilter filter) {
        List<Map<String, Object>> conditions = new ArrayList<>();
        conditions.add(Map.of("inMailbox", filter.mailboxId()));
        if (filter.search() != null && !filter.search().isBlank()) {
            conditions.add(Map.of("text", filter.search().trim()));
        }
        if (filter.unreadOnly()) {
            conditions.add(Map.of("notKeyword", StalwartMailConstant.KEYWORD_SEEN));
        }
        if (filter.withoutDrafts()) {
            conditions.add(Map.of("notKeyword", StalwartMailConstant.KEYWORD_DRAFT));
        }
        return Map.of("operator", "AND", "conditions", conditions);
    }

    private List<StalwartEmail> selectEmails(JsonNode foundIds, JsonNode answer) {
        Map<String, StalwartEmail> emailsById = new HashMap<>();
        for (JsonNode email : answer.path("list")) {
            StalwartEmail read = objectMapper.treeToValue(email, StalwartEmail.class);
            emailsById.put(read.id(), read);
        }
        List<StalwartEmail> emails = new ArrayList<>();
        for (JsonNode foundId : foundIds) {
            StalwartEmail email = emailsById.get(foundId.asString(""));
            if (email != null) {
                emails.add(email);
            }
        }
        return emails;
    }

    private Optional<StalwartEmail> findFirstEmail(JsonNode answer) {
        JsonNode email = answer.path("list").path(0);
        if (email.isMissingNode()) {
            return Optional.empty();
        }
        return Optional.of(objectMapper.treeToValue(email, StalwartEmail.class));
    }
}
