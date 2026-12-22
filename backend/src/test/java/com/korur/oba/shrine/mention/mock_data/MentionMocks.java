package com.korur.oba.shrine.mention.mock_data;

// 3. Java SDK
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Builders for the mention tokens the mention tests share, written as they appear in stored text.
 *
 * Bigger picture:
 * Keeps the token forms in one place, so every mention test reads the same stored text and a
 * change to the token grammar is made here once instead of in each test.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class MentionMocks {

    private MentionMocks() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static String userToken(UUID userId) {
        return "<@" + userId + ">";
    }

    public static String entityToken(MentionEntityType type, UUID entityId) {
        return "<#" + type.name().toLowerCase(Locale.ROOT) + ":" + entityId + ">";
    }

    public static String legacyTicketToken(UUID ticketId) {
        return "<#" + ticketId + ">";
    }
}
