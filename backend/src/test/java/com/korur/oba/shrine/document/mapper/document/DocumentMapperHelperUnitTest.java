package com.korur.oba.shrine.document.mapper.document;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.relation.service.RelationQueryService;
import com.korur.oba.shrine.document.dto.response.document.embedded.DocumentUserEmbeddedResponse;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.enums.document.DocumentEntityType;
import com.korur.oba.shrine.document.enums.document.DocumentKind;
import com.korur.oba.shrine.document.helper.common.DocumentFileStorage;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.legalentity.entity.LegalEntity;
import com.korur.oba.shrine.legalentity.service.LegalEntityQueryService;
import com.korur.oba.shrine.storage.service.attachment.AttachmentQueryService;

/**
 * Purpose:
 * Proves that the detail of a document carries the values its kind has: a FILE document gets a
 * download URL signed with its original name and no legal entity, an HTML document no download URL.
 *
 * Bigger picture:
 * The mapper helper reads the values other domains own; a FILE document names none of them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
@ExtendWith(MockitoExtension.class)
class DocumentMapperHelperUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DocumentMapper documentMapper;

    @Mock
    private RelationQueryService relationQueryService;

    @Mock
    private LegalEntityQueryService legalEntityQueryService;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private AttachmentQueryService attachmentQueryService;

    @Mock
    private DocumentFileStorage documentFileStorage;

    private DocumentMapperHelper helper;

    /**
     * Purpose:
     * Builds the helper on its mocks.
     *
     * Bigger picture:
     * Every test starts from a fresh helper.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @BeforeEach
    void setUp() {
        helper = new DocumentMapperHelper(documentMapper, relationQueryService, legalEntityQueryService,
                userQueryService, attachmentQueryService, documentFileStorage);
    }

    /**
     * Purpose:
     * Groups the tests of mapping one document to its detail.
     *
     * Bigger picture:
     * The detail is what a user opens or downloads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Nested
    @DisplayName("Mapping a document to its detail")
    class ToDetailResponse {

        /**
         * Purpose:
         * Proves that a FILE document gets a download URL signed with its original name and reads no legal entity.
         *
         * Bigger picture:
         * A FILE document is issued by no legal entity, and its blob name is a UUID.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A FILE document gets a download URL with its original name and no legal entity")
        void fileDocument_signsTheFileUrlWithItsNameAndReadsNoLegalEntity() {
            // Arrange
            Document document = Document.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .kind(DocumentKind.FILE).fileBlobUrl("https://blob/c/3f1c.docx").fileName("Offerte.docx")
                    .updatedById(UUID.randomUUID()).build();
            when(documentFileStorage.signDownloadUrl("https://blob/c/3f1c.docx", "Offerte.docx"))
                    .thenReturn("https://blob/c/3f1c.docx?sig=x");

            // Act
            helper.toDetailResponse(organizationId, document);

            // Assert
            verify(documentMapper).toDetailResponse(eq(document), isNull(), isNull(),
                    any(DocumentUserEmbeddedResponse.class), eq(List.of()), eq("https://blob/c/3f1c.docx?sig=x"));
            verifyNoInteractions(legalEntityQueryService);
        }

        /**
         * Purpose:
         * Proves that an HTML document gets no download URL and keeps its legal entity's short name.
         *
         * Bigger picture:
         * The HTML and PDF of an HTML document are signed by the mapper itself.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("An HTML document gets no download URL and shows its legal entity")
        void htmlDocument_hasNoFileUrlAndShowsItsLegalEntity() {
            // Arrange
            UUID legalEntityId = UUID.randomUUID();
            Document document = Document.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .entityType(DocumentEntityType.RELATION).entityId(UUID.randomUUID()).legalEntityId(legalEntityId)
                    .updatedById(UUID.randomUUID()).build();
            when(legalEntityQueryService.getEntity(organizationId, legalEntityId))
                    .thenReturn(LegalEntity.builder().shortName("Korur").build());

            // Act
            helper.toDetailResponse(organizationId, document);

            // Assert
            verify(documentMapper).toDetailResponse(eq(document), isNull(), eq("Korur"),
                    any(DocumentUserEmbeddedResponse.class), eq(List.of()), isNull());
            verify(documentFileStorage, never()).signDownloadUrl(anyString(), anyString());
        }
    }
}
