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

import static com.korur.oba.connect.stalwart.constant.StalwartJmapConstant.*;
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

    private final StalwartJmapClient jmapClient;
    private final StalwartAnswerReader answerReader;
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
        this.answerReader = new StalwartAnswerReader(objectMapper, loggingService);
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
        StalwartMethodCall listFolders = new StalwartMethodCall(METHOD_MAILBOX_GET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_PROPERTIES, StalwartMailConstant.MAILBOX_PROPERTIES), CALL_FOLDERS);
        // One request with the user's own token
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_MAIL,
                List.of(listFolders));
        // The answer as Oba reads it
        List<StalwartMailbox> folders = selectMailboxes(answers.find(CALL_FOLDERS));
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
        StalwartMethodCall findNewest = new StalwartMethodCall(METHOD_EMAIL_QUERY,
                buildQuery(accountId, buildFilter(filter), olderThanId, limit), CALL_NEWEST);
        // Read them in the same request, by the ids just found
        StalwartMethodCall readFound = new StalwartMethodCall(METHOD_EMAIL_GET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_IDS_FOUND_BY, Map.of(FIELD_RESULT_OF, CALL_NEWEST, FIELD_NAME, METHOD_EMAIL_QUERY,
                        FIELD_PATH, VALUE_PATH_IDS),
                FIELD_PROPERTIES, StalwartMailConstant.SUMMARY_PROPERTIES), CALL_MAILS);
        // Both in one request, which saves a second call to the server
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_MAIL,
                List.of(findNewest, readFound));
        // The server returns the mails in any order, so they are put in the order they were found
        List<StalwartEmail> emails = selectEmails(answers.find(CALL_NEWEST).path(FIELD_IDS), answers.find(CALL_MAILS));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAILS_LISTED, emails.size(), accountId);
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
        // Ask for the mail with the names and sizes of its parts, but not for their text
        StalwartMethodCall readMail = new StalwartMethodCall(METHOD_EMAIL_GET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_IDS, List.of(emailId),
                FIELD_PROPERTIES, StalwartMailConstant.DETAIL_PROPERTIES,
                FIELD_BODY_PROPERTIES, StalwartMailConstant.PART_PROPERTIES), CALL_MAIL);
        // One request with the user's own token
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_MAIL,
                List.of(readMail));
        // A mail that is not there leaves the list empty
        Optional<StalwartEmail> email = findFirstEmail(answers.find(CALL_MAIL));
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
        // Ask for the text of every part, each cut at the size the caller can hold
        StalwartMethodCall readTexts = new StalwartMethodCall(METHOD_EMAIL_GET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_IDS, List.of(emailId),
                FIELD_PROPERTIES, StalwartMailConstant.TEXT_PROPERTIES,
                FIELD_FETCH_TEXT_BODY_VALUES, true,
                FIELD_FETCH_HTML_BODY_VALUES, true,
                FIELD_MAX_BODY_VALUE_BYTES, maxPartBytes), CALL_TEXTS);
        // One request with the user's own token
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_MAIL,
                List.of(readTexts));
        // Each part by the id the mail names it with
        Map<String, StalwartEmailText> texts = selectTexts(answers.find(CALL_TEXTS));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, TEXTS_READ, emailId, texts.size());
        return texts;
    }

    /**
     * Finds the newest mails outside some folders whose subject has the words of one of these, with their files. The
     * words can be in another order or among others, so look at what a mail holds before relying on it.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the mailbox
     * @param subjects    the subjects, at least one
     * @param exceptIds   the folders whose mails are left out, or none
     * @param limit       the most mails to return
     * @return the mails with their id and files only, newest first
     */
    public List<StalwartEmail> findEmailsBySubject(String accessToken, String accountId, Collection<String> subjects,
                                                   List<String> exceptIds, int limit) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SUBJECTS_FINDING, subjects.size(), accountId);
        // Find the newest mails that have one of them
        StalwartMethodCall findNewest = new StalwartMethodCall(METHOD_EMAIL_QUERY,
                buildQuery(accountId, buildSubjectFilter(subjects, exceptIds), null, limit), CALL_NEWEST);
        // Read their files in the same request, by the ids just found
        StalwartMethodCall readFound = new StalwartMethodCall(METHOD_EMAIL_GET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_IDS_FOUND_BY, Map.of(FIELD_RESULT_OF, CALL_NEWEST, FIELD_NAME, METHOD_EMAIL_QUERY,
                        FIELD_PATH, VALUE_PATH_IDS),
                FIELD_PROPERTIES, StalwartMailConstant.FILE_PROPERTIES,
                FIELD_BODY_PROPERTIES, StalwartMailConstant.PART_PROPERTIES), CALL_MAILS);
        // Both in one request, which saves a second call to the server
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_MAIL,
                List.of(findNewest, readFound));
        // The server returns the mails in any order, so they are put in the order they were found
        List<StalwartEmail> emails = selectEmails(answers.find(CALL_NEWEST).path(FIELD_IDS), answers.find(CALL_MAILS));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SUBJECTS_FOUND, emails.size(), accountId);
        return emails;
    }

    private Map<String, Object> buildSubjectFilter(Collection<String> subjects, List<String> exceptIds) {
        List<Map<String, Object>> titles = new ArrayList<>();
        // One of them is enough
        for (String subject : subjects) {
            titles.add(Map.of(FIELD_SUBJECT, subject));
        }
        List<Map<String, Object>> conditions = new ArrayList<>();
        conditions.add(Map.of(FIELD_OPERATOR, VALUE_OR, FIELD_CONDITIONS, titles));
        // A mail that is also in another folder still counts
        if (!exceptIds.isEmpty()) {
            conditions.add(Map.of(FIELD_IN_MAILBOX_OTHER_THAN, exceptIds));
        }
        return Map.of(FIELD_OPERATOR, VALUE_AND, FIELD_CONDITIONS, conditions);
    }

    private Map<String, StalwartEmailText> selectTexts(JsonNode answer) {
        Map<String, StalwartEmailText> texts = new HashMap<>();
        // Each part of the text goes under the id the mail names it with
        for (Map.Entry<String, JsonNode> text : answer.path(FIELD_LIST).path(0).path(FIELD_BODY_VALUES).properties()) {
            texts.put(text.getKey(), answerReader.read(text.getValue(), StalwartEmailText.class));
        }
        return texts;
    }

    private List<StalwartMailbox> selectMailboxes(JsonNode answer) {
        List<StalwartMailbox> folders = new ArrayList<>();
        // Every folder, also one the user made, which has no role
        for (JsonNode folder : answer.path(FIELD_LIST)) {
            folders.add(answerReader.read(folder, StalwartMailbox.class));
        }
        return folders;
    }

    private Map<String, Object> buildQuery(String accountId, Map<String, Object> filter, String olderThanId,
                                           int limit) {
        Map<String, Object> query = new HashMap<>();
        query.put(FIELD_ACCOUNT_ID, accountId);
        query.put(FIELD_FILTER, filter);
        query.put(FIELD_SORT, List.of(Map.of(FIELD_PROPERTY, FIELD_RECEIVED_AT, FIELD_IS_ASCENDING, false)));
        query.put(FIELD_LIMIT, limit);
        // Without a mail to go on after, the list starts at the newest
        if (olderThanId != null) {
            // Counted from that mail and not from the top, so mail that arrives meanwhile shifts nothing
            query.put(FIELD_ANCHOR, olderThanId);
            query.put(FIELD_ANCHOR_OFFSET, 1);
        }
        return query;
    }

    private Map<String, Object> buildFilter(StalwartEmailFilter filter) {
        List<Map<String, Object>> conditions = new ArrayList<>();
        conditions.add(Map.of(FIELD_IN_MAILBOX, filter.mailboxId()));
        // Without a search the words of a mail do not matter
        if (filter.search() != null && !filter.search().isBlank()) {
            conditions.add(Map.of(FIELD_TEXT, filter.search().trim()));
        }
        // The server knows read mail by its mark, and unread mail by the lack of it
        if (filter.unreadOnly()) {
            conditions.add(Map.of(FIELD_NOT_KEYWORD, StalwartMailConstant.KEYWORD_SEEN));
        }
        // A draft keeps its mark wherever it is
        if (filter.withoutDrafts()) {
            conditions.add(Map.of(FIELD_NOT_KEYWORD, StalwartMailConstant.KEYWORD_DRAFT));
        }
        return Map.of(FIELD_OPERATOR, VALUE_AND, FIELD_CONDITIONS, conditions);
    }

    private List<StalwartEmail> selectEmails(JsonNode foundIds, JsonNode answer) {
        Map<String, StalwartEmail> emailsById = new HashMap<>();
        // Remember each mail by its id, to find it again below
        for (JsonNode email : answer.path(FIELD_LIST)) {
            StalwartEmail read = answerReader.read(email, StalwartEmail.class);
            emailsById.put(read.id(), read);
        }
        List<StalwartEmail> emails = new ArrayList<>();
        // Go through the mails in the order they were found, newest first
        for (JsonNode foundId : foundIds) {
            StalwartEmail email = emailsById.get(foundId.asString(""));
            // A mail deleted between the two methods was found but not read, so it is left out of the list
            if (email != null) {
                emails.add(email);
            }
        }
        return emails;
    }

    private Optional<StalwartEmail> findFirstEmail(JsonNode answer) {
        JsonNode email = answer.path(FIELD_LIST).path(0);
        // The server leaves out a mail that the mailbox does not have
        if (email.isMissingNode()) {
            return Optional.empty();
        }
        return Optional.of(answerReader.read(email, StalwartEmail.class));
    }
}
