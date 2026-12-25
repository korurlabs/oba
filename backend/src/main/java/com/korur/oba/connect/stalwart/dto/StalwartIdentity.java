package com.korur.oba.connect.stalwart.dto;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * An address a user may send from: their own, or one of a group they are in.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param id    the server's id
 * @param name  the name recipients see
 * @param email the address
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StalwartIdentity(String id, String name, String email) {
}
