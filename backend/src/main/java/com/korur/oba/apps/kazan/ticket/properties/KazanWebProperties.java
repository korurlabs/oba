package com.korur.oba.apps.kazan.ticket.properties;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.TicketExpirationConstant;

/**
 * Purpose:
 * Where the Kazan web app runs, so that an email about a ticket links to the ticket page of the same
 * environment.
 *
 * Bigger picture:
 * Without the property the production host is used.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param webUrl the web app's origin, without a trailing path
 */
@ConfigurationProperties(prefix = "kazan")
public record KazanWebProperties(
        @DefaultValue(TicketExpirationConstant.WEB_URL_DEFAULT)
        String webUrl
) {
}
