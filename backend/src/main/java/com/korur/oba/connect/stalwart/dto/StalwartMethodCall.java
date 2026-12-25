package com.korur.oba.connect.stalwart.dto;

// 3. Java SDK
import java.util.Map;

/**
 * One JMAP method of a request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param name      the method, such as Email/query
 * @param arguments its arguments, as JMAP names them
 * @param callId    names this call within the request, so its answer is found and a later call can refer to it
 */
public record StalwartMethodCall(String name, Map<String, Object> arguments, String callId) {
}
