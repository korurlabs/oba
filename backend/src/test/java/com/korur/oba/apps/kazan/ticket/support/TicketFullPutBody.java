package com.korur.oba.apps.kazan.ticket.support;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 2. Third-party
import tools.jackson.databind.ObjectMapper;

/**
 * Builds the body of PUT /kazan/boards/{boardId}/tickets/{ticketId} the way a client does: it takes the ticket
 * as the detail endpoint answered it, sends every field back, and replaces only the fields a test changes. A field
 * a test sets to null is sent as null, which clears it.
 */
public final class TicketFullPutBody {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final List<String> COPIED_FIELDS = List.of("title", "description", "type", "status", "priority",
            "missionRank", "percentage", "weight", "rca", "lessonsLearned", "dueDate", "version");

    private static final List<String> DRILL_FIELDS = List.of("type", "runbookId", "playbookId", "intervalMonths",
            "hypothesis", "scope", "allowedFaults", "abortConditions", "rollback", "scenario",
            "successCriteria", "outcome");

    private static final List<String> EXPIRATION_FIELDS = List.of("type", "expiresAt", "firstReminderDays",
            "renewalMonths", "assetId");

    private TicketFullPutBody() {
    }

    /**
     * The full-replacement body for the ticket a detail answer describes, with the fields of the changes object
     * replaced. The answer is the whole response body, with the ticket under data.
     *
     * @param detailAnswer the JSON a GET of the ticket answered
     * @param changes      a JSON object of request fields to replace, such as {"title":"New"}; null changes none
     */
    @SuppressWarnings("unchecked")
    public static String of(String detailAnswer, String changes) {
        Map<String, Object> answer = JSON.readValue(detailAnswer, Map.class);
        Map<String, Object> ticket = (Map<String, Object>) answer.get("data");
        Map<String, Object> body = new LinkedHashMap<>();
        for (String field : COPIED_FIELDS) {
            body.put(field, ticket.get(field));
        }
        body.put("projectId", idOf(ticket.get("project"), "id"));
        body.put("milestoneId", idOf(ticket.get("milestone"), "id"));
        body.put("controlId", idOf(ticket.get("control"), "id"));
        body.put("vulnerabilityId", idOf(ticket.get("vulnerability"), "id"));
        body.put("playbookId", ticket.get("playbookId"));
        body.put("parentTicketId", ticket.get("parentTicketId"));
        body.put("assigneeIds", idsOf(ticket.get("assignees"), "userId"));
        body.put("reviewerIds", idsOf(ticket.get("reviewers"), "userId"));
        body.put("labelIds", idsOf(ticket.get("labels"), "id"));
        body.put("drill", nestedOf(ticket.get("drill"), DRILL_FIELDS));
        body.put("expiration", nestedOf(ticket.get("expiration"), EXPIRATION_FIELDS));
        if (changes != null) {
            Map<String, Object> replaced = JSON.readValue(changes, Map.class);
            body.putAll(replaced);
        }
        return JSON.writeValueAsString(body);
    }

    @SuppressWarnings("unchecked")
    private static Object idOf(Object summary, String idField) {
        if (summary == null) {
            return null;
        }
        return ((Map<String, Object>) summary).get(idField);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> idsOf(Object entries, String idField) {
        List<Object> ids = new ArrayList<>();
        if (entries == null) {
            return ids;
        }
        for (Object entry : (List<Object>) entries) {
            ids.add(((Map<String, Object>) entry).get(idField));
        }
        return ids;
    }

    @SuppressWarnings("unchecked")
    private static Object nestedOf(Object nestedAnswer, List<String> requestFields) {
        if (nestedAnswer == null) {
            return null;
        }
        Map<String, Object> nested = new LinkedHashMap<>();
        for (String field : requestFields) {
            nested.put(field, ((Map<String, Object>) nestedAnswer).get(field));
        }
        return nested;
    }
}
