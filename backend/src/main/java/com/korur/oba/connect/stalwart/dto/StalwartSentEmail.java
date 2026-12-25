package com.korur.oba.connect.stalwart.dto;

/**
 * What became of a mail that was handed to the server to send.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param emailId      the mail
 * @param submissionId its sending, which can be canceled for a short time; null when the server refused to send it, or
 *                     no longer knows it
 * @param refusal      why the server refused to send it, in its own words; null when it did not
 */
public record StalwartSentEmail(String emailId, String submissionId, String refusal) {

    /** Whether the server refused to send it. */
    public boolean isRefused() {
        return refusal != null;
    }
}
