package com.korur.oba.connect.stalwart.dto;

// 3. Java SDK
import java.util.List;

/**
 * What a user's token opens on the mail server. An account that is not listed here is out of the user's reach.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param ownAccount the user's own mailbox
 * @param accounts   every account the user may open, their own included
 */
public record StalwartSession(StalwartAccount ownAccount, List<StalwartAccount> accounts) {
}
