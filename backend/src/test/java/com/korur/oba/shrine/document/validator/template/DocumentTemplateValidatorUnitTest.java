package com.korur.oba.shrine.document.validator.template;

// 1. Framework-level
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.any;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.entity.template.DocumentTemplate;
import com.korur.oba.shrine.document.enums.common.DocumentLanguage;
import com.korur.oba.shrine.document.enums.common.DocumentType;
import com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError;
import com.korur.oba.shrine.document.repository.template.DocumentTemplateRepository;

@ExtendWith(MockitoExtension.class)
class DocumentTemplateValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DocumentTemplateRepository documentTemplateRepository;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DocumentTemplateValidator validator;

    @Nested
    class EnsureTemplateExists {

        @Test
        void templateOfOrganization_returnsIt() {
            // Arrange
            UUID templateId = UUID.randomUUID();
            DocumentTemplate template = DocumentTemplate.builder().id(templateId).build();
            when(documentTemplateRepository.findByIdAndOrganizationId(templateId, organizationId))
                    .thenReturn(Optional.of(template));

            // Act
            DocumentTemplate result = validator.ensureTemplateExists(organizationId, templateId);

            // Assert
            assertThat(result).isSameAs(template);
        }

        @Test
        void templateMissingOrOfAnotherOrganization_throwsNotFound() {
            // Arrange
            UUID templateId = UUID.randomUUID();
            when(documentTemplateRepository.findByIdAndOrganizationId(templateId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and assert
            assertThatThrownBy(() -> validator.ensureTemplateExists(organizationId, templateId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainDocumentError.NOT_DOCUMENT_TEMPLATE_FOUND.getCode()));
        }
    }

    @Nested
    class EnsureNameFree {

        @Test
        void createAndNameFree_passes() {
            // Arrange
            when(documentTemplateRepository.existsByOrganizationIdAndNameIgnoreCaseAndLanguage(
                    organizationId, "First contact", DocumentLanguage.NL)).thenReturn(false);

            // Act and assert
            assertThatCode(() -> validator.ensureNameFree(organizationId, "First contact", DocumentLanguage.NL, null))
                    .doesNotThrowAnyException();
        }

        @Test
        void createAndNameTaken_throwsConflictWithTheNameTakenCode() {
            // Arrange
            when(documentTemplateRepository.existsByOrganizationIdAndNameIgnoreCaseAndLanguage(
                    organizationId, "First contact", DocumentLanguage.NL)).thenReturn(true);

            // Act and assert
            assertThatThrownBy(() -> validator.ensureNameFree(organizationId, "First contact",
                    DocumentLanguage.NL, null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainDocumentError.STA_DOCUMENT_TEMPLATE_NAME_TAKEN.getCode()));
        }

        @Test
        void update_asksWithoutTheTemplateItself() {
            // Arrange
            UUID templateId = UUID.randomUUID();
            when(documentTemplateRepository.existsByOrganizationIdAndNameIgnoreCaseAndLanguageAndIdNot(
                    organizationId, "First contact", DocumentLanguage.EN, templateId)).thenReturn(false);

            // Act
            validator.ensureNameFree(organizationId, "First contact", DocumentLanguage.EN, templateId);

            // Assert
            verify(documentTemplateRepository).existsByOrganizationIdAndNameIgnoreCaseAndLanguageAndIdNot(
                    organizationId, "First contact", DocumentLanguage.EN, templateId);
            verify(documentTemplateRepository, never())
                    .existsByOrganizationIdAndNameIgnoreCaseAndLanguage(any(), any(), any());
        }

        @Test
        void updateAndNameTakenByAnotherTemplate_throwsConflict() {
            // Arrange
            UUID templateId = UUID.randomUUID();
            when(documentTemplateRepository.existsByOrganizationIdAndNameIgnoreCaseAndLanguageAndIdNot(
                    organizationId, "NDA", DocumentLanguage.TR, templateId)).thenReturn(true);

            // Act and assert
            assertThatThrownBy(() -> validator.ensureNameFree(organizationId, "NDA", DocumentLanguage.TR, templateId))
                    .isInstanceOf(ConflictException.class);
        }
    }

    @Nested
    class SignatureRules {

        private DocumentTemplate template(DocumentType type, String htmlBlobUrl, String pdfBlobUrl) {
            return DocumentTemplate.builder().id(UUID.randomUUID()).type(type).htmlBlobUrl(htmlBlobUrl)
                    .pdfBlobUrl(pdfBlobUrl).build();
        }

        private void assertCode(Throwable thrown, ExceptionDomainDocumentError error) {
            assertThat(thrown).isInstanceOfSatisfying(ApplicationException.class, (ApplicationException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo(error.getCode()));
        }

        @Test
        void ensureTypeChangeAllowed_templateWithFilesAcrossSignature_throwsTypeLocked() {
            DocumentTemplate nda = template(DocumentType.NDA, "https://blob/a.html", "https://blob/a.pdf");
            DocumentTemplate signature = template(DocumentType.SIGNATURE, "https://blob/s.html", null);

            assertCode(catchThrowable(() -> validator.ensureTypeChangeAllowed(nda, DocumentType.SIGNATURE)),
                    ExceptionDomainDocumentError.STA_DOCUMENT_TEMPLATE_TYPE_LOCKED);
            assertCode(catchThrowable(() -> validator.ensureTypeChangeAllowed(signature, DocumentType.NDA)),
                    ExceptionDomainDocumentError.STA_DOCUMENT_TEMPLATE_TYPE_LOCKED);
        }

        @Test
        void ensureTypeChangeAllowed_withoutFilesOrBetweenFileTypes_passes() {
            DocumentTemplate empty = template(DocumentType.NDA, null, null);
            DocumentTemplate nda = template(DocumentType.NDA, "https://blob/a.html", "https://blob/a.pdf");

            assertThatCode(() -> validator.ensureTypeChangeAllowed(empty, DocumentType.SIGNATURE))
                    .doesNotThrowAnyException();
            assertThatCode(() -> validator.ensureTypeChangeAllowed(nda, DocumentType.CONTRACT))
                    .doesNotThrowAnyException();
        }

        @Test
        void ensureNotSignature_signature_throwsNotUsable() {
            assertCode(catchThrowable(() -> validator.ensureNotSignature(
                    template(DocumentType.SIGNATURE, "https://blob/s.html", null))),
                    ExceptionDomainDocumentError.VAL_DOCUMENT_NOT_USABLE);
            assertThatCode(() -> validator.ensureNotSignature(template(DocumentType.NDA, null, null)))
                    .doesNotThrowAnyException();
        }

        @Test
        void ensureSignatureReady_signatureWithoutHtmlOrOtherType_throwsNotUsable() {
            assertCode(catchThrowable(() -> validator.ensureSignatureReady(template(DocumentType.SIGNATURE, null, null))),
                    ExceptionDomainDocumentError.VAL_DOCUMENT_NOT_USABLE);
            assertCode(catchThrowable(() -> validator.ensureSignatureReady(
                    template(DocumentType.NDA, "https://blob/a.html", "https://blob/a.pdf"))),
                    ExceptionDomainDocumentError.VAL_DOCUMENT_NOT_USABLE);
            assertThatCode(() -> validator.ensureSignatureReady(template(DocumentType.SIGNATURE, "https://blob/s.html",
                    null))).doesNotThrowAnyException();
        }

        @Test
        void isReady_signatureNeedsOnlyItsHtml() {
            assertThat(template(DocumentType.SIGNATURE, "https://blob/s.html", null).isReady()).isTrue();
            assertThat(template(DocumentType.NDA, "https://blob/a.html", null).isReady()).isFalse();
        }
    }
}
