package com.korur.oba.shrine.mention.enums;

// 1. Framework-level
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class MentionEntityTypeUnitTest {

    /**
     * Purpose:
     * Pins the mentionable entity types and their order.
     *
     * Bigger picture:
     * The type is stored as text in a column with no check on its values, so a type added or removed in code
     * only is caught here.
     */
    @Test
    void values_isOnlyUser() {
        assertArrayEquals(new MentionEntityType[] {MentionEntityType.USER}, MentionEntityType.values());
    }

    /**
     * Purpose:
     * Checks that a user belongs to no app.
     *
     * Bigger picture:
     * Users exist across apps, so a user mention needs no app access rule.
     */
    @Test
    void findApp_user_isEmpty() {
        assertEquals(Optional.empty(), MentionEntityType.USER.findApp());
    }

    /**
     * Purpose:
     * Checks that a user is not mentioned through a typed token.
     *
     * Bigger picture:
     * A user is mentioned only through a user mention of the form of an at sign and an id.
     */
    @Test
    void isTokenTarget_user_isFalse() {
        assertFalse(MentionEntityType.USER.isTokenTarget());
    }
}
