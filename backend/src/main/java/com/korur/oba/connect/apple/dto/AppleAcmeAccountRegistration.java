package com.korur.oba.connect.apple.dto;

// 3. Java SDK
import java.util.UUID;

/**
 * The account a new-account request resolved to.
 *
 * @param accountId the account
 * @param created   true when the request created it, false when the key already had one
 */
public record AppleAcmeAccountRegistration(UUID accountId, boolean created) {
}
