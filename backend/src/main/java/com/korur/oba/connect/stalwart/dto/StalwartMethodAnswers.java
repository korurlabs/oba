package com.korur.oba.connect.stalwart.dto;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.util.Map;

/**
 * The answers to a JMAP request, by the id of each call. Every call has one: a refused or missing answer never
 * gets this far.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param byCallId each call's answer
 */
public record StalwartMethodAnswers(Map<String, JsonNode> byCallId) {

    /**
     * Returns the answer to a call.
     *
     * @param callId the id the call was sent with
     * @return its answer
     */
    public JsonNode find(String callId) {
        return byCallId.get(callId);
    }
}
