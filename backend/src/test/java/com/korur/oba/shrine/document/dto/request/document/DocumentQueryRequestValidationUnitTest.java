package com.korur.oba.shrine.document.dto.request.document;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static com.korur.oba.apps.otak.support.RequestValidationSupport.violations;
import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.constant.document.DocumentConstant;

/**
 * Purpose:
 * Proves that the document list refuses folderId together with rootOnly=true and accepts every other folder
 * filter.
 *
 * Bigger picture:
 * The two folder filters exclude each other, and the refusal must happen before any query runs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
class DocumentQueryRequestValidationUnitTest {

    private static final String CONFLICT = "folderFilterUnambiguous: "
            + DocumentConstant.FOLDER_FILTER_CONFLICT_MESSAGE;

    /**
     * Purpose:
     * Proves that folderId together with rootOnly=true is refused with the conflict message.
     *
     * Bigger picture:
     * Such a request can match no document and points at a client mistake.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    void folderIdTogetherWithRootOnlyTrue_isRefused() {
        // Arrange
        DocumentQueryRequest request = new DocumentQueryRequest();
        request.setFolderId(UUID.randomUUID());
        request.setRootOnly(true);

        // Act
        Set<String> found = violations(request);

        // Assert
        assertThat(found).containsExactly(CONFLICT);
    }

    /**
     * Purpose:
     * Proves that folderId alone is accepted.
     *
     * Bigger picture:
     * Listing one folder is the main use of the filter.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    void folderIdAlone_isAccepted() {
        // Arrange
        DocumentQueryRequest request = new DocumentQueryRequest();
        request.setFolderId(UUID.randomUUID());

        // Act
        Set<String> found = violations(request);

        // Assert
        assertThat(found).isEmpty();
    }

    /**
     * Purpose:
     * Proves that rootOnly=true alone is accepted.
     *
     * Bigger picture:
     * Listing the root level is the other use of the filter.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    void rootOnlyTrueAlone_isAccepted() {
        // Arrange
        DocumentQueryRequest request = new DocumentQueryRequest();
        request.setRootOnly(true);

        // Act
        Set<String> found = violations(request);

        // Assert
        assertThat(found).isEmpty();
    }

    /**
     * Purpose:
     * Proves that folderId together with rootOnly=false is accepted.
     *
     * Bigger picture:
     * A false rootOnly asks for nothing, so it must not conflict.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    void folderIdTogetherWithRootOnlyFalse_isAccepted() {
        // Arrange
        DocumentQueryRequest request = new DocumentQueryRequest();
        request.setFolderId(UUID.randomUUID());
        request.setRootOnly(false);

        // Act
        Set<String> found = violations(request);

        // Assert
        assertThat(found).isEmpty();
    }

    /**
     * Purpose:
     * Proves that a request without a folder filter is accepted.
     *
     * Bigger picture:
     * Clients that know nothing of folders keep working.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    void noFolderFilter_isAccepted() {
        // Arrange
        DocumentQueryRequest request = new DocumentQueryRequest();

        // Act
        Set<String> found = violations(request);

        // Assert
        assertThat(found).isEmpty();
    }
}
