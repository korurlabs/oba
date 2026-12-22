package com.korur.oba.shrine.mention.constant.controller;

/**
 * Purpose:
 * Response messages of the mention endpoints.
 *
 * Bigger picture:
 * A client receives these texts in the message field of the response, next to the data.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class MentionControllerResponseConstant {

    private MentionControllerResponseConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESPONSE_MENTIONED_IN_RETRIEVED = "Mentioned-in sources retrieved successfully";
    public static final String RESPONSE_MENTION_TARGETS_RETRIEVED = "Mention targets retrieved successfully";
    public static final String RESPONSE_MENTIONS_RESOLVED = "Mentions resolved successfully";
}
