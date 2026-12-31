package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK

// 4. Internal

class AgentRunTicketTextUnitTest {

    /**
     * The same title and description give the same digest, written as 64 lower-case hexadecimal characters.
     */
    @Test
    void sha256_sameText_sameDigestOf64LowerCaseHexCharacters() {
        String digest = AgentRunTicketText.sha256("Add export", "Export the board as CSV.");

        assertThat(digest).isEqualTo(AgentRunTicketText.sha256("Add export", "Export the board as CSV."));
        assertThat(digest).matches("[0-9a-f]{64}");
    }

    /**
     * A null description gives the same digest as an empty one.
     */
    @Test
    void sha256_nullDescription_countsAsEmpty() {
        assertThat(AgentRunTicketText.sha256("Add export", null))
                .isEqualTo(AgentRunTicketText.sha256("Add export", ""));
    }

    // Text moved from the title into the description is a changed ticket.
    /**
     * Moving text from the title to the description changes the digest, although the joined text stays the same.
     */
    @Test
    void sha256_textMovedBetweenTitleAndDescription_changesTheDigest() {
        assertThat(AgentRunTicketText.sha256("Add export", "now"))
                .isNotEqualTo(AgentRunTicketText.sha256("Add", " exportnow"));
    }

    /**
     * An edited description changes the digest, so the approval view can tell that the ticket changed after the plan
     * was made.
     */
    @Test
    void sha256_descriptionEdited_changesTheDigest() {
        assertThat(AgentRunTicketText.sha256("Add export", "CSV"))
                .isNotEqualTo(AgentRunTicketText.sha256("Add export", "CSV and Excel"));
    }
}
