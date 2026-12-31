package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level

// 2. Third-party
import org.apache.commons.codec.digest.DigestUtils;

// 3. Java SDK
import java.nio.charset.StandardCharsets;

// 4. Internal

/**
 * The digest of a ticket's title and description, as a run's brief served them. A plan version keeps
 * the digest of the text it was made from, so the approval view can tell when the ticket changed
 * after the plan. Each part is prefixed with its length, so moving text from the title into the
 * description changes the digest.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunTicketText {

    private AgentRunTicketText() {
    }

    /**
     * @param title       the ticket title
     * @param description the ticket description; null counts as empty
     * @return the SHA-256 of both, as 64 lower-case hexadecimal characters
     */
    public static String sha256(String title, String description) {
        String safeTitle = title == null ? "" : title;
        String safeDescription = description == null ? "" : description;
        String canonical = safeTitle.length() + ":" + safeTitle + "\n" + safeDescription.length() + ":"
                + safeDescription;
        return DigestUtils.sha256Hex(canonical.getBytes(StandardCharsets.UTF_8));
    }
}
