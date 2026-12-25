package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailAccountSyncResponse;

/**
 * Maps what happens to mail accounts.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@Component
public class MailAccountMapper {

    /**
     * Maps the queued accounts of an organization.
     *
     * @param queued how many members were queued
     * @return the answer for the administrator who asked
     */
    public MailAccountSyncResponse toSyncResponse(int queued) {
        // Only the number: whether each worked out is known later
        return MailAccountSyncResponse.builder()
                .queued(queued)
                .build();
    }
}
