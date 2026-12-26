package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 4. Internal
import com.korur.oba.apps.drive.document.dto.response.DocumentDetailResponse;
import com.korur.oba.apps.mail.dto.response.MailboxDriveResponse;

/**
 * Maps what Drive answers about a saved file.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@Component
public class MailboxDriveMapper {

    /**
     * Maps the document a file became.
     *
     * @param document the document
     * @return what the web app needs to open it in Drive
     */
    public MailboxDriveResponse toResponse(DocumentDetailResponse document) {
        // Its name and folder are Drive's to show
        return MailboxDriveResponse.builder()
                .documentId(document.id())
                .build();
    }
}
