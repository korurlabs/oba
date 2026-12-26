package com.korur.oba.connect.stalwart.dto;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A place of an event: a room or an address, or an online meeting. Whoever wrote the event chose both texts, so
 * neither is checked.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 * @param name what it is called, or null
 * @param uri  where an online meeting is joined, or null
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StalwartEventLocation(String name, String uri) {
}
