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

class DocumentQueryRequestValidationUnitTest {

    private static final String CONFLICT = "folderFilterUnambiguous: "
            + DocumentConstant.FOLDER_FILTER_CONFLICT_MESSAGE;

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
