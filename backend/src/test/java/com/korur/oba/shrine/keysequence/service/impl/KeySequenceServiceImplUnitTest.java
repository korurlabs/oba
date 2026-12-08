package com.korur.oba.shrine.keysequence.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.dto.request.KeySequencePrefixRequest;
import com.korur.oba.shrine.keysequence.dto.request.KeySequencePrefixesUpdateRequest;
import com.korur.oba.shrine.keysequence.dto.response.KeySequencePrefixResponse;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.repository.KeySequenceRepository;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.validator.KeySequenceValidator;

/**
 * Purpose:
 * Pins the key sequence writes: each number comes from the atomic counter upsert of its own organization and kind,
 * with the kind's default prefix for a first row, and a prefix save goes through the atomic prefix upsert.
 *
 * Bigger picture:
 * Keys such as KCTL-23 or KVE-04 are cited in audits, so numbers must never repeat under concurrent creates or cross
 * from one kind to another, and a prefix save must not touch the counter.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Key sequence writes")
class KeySequenceServiceImplUnitTest {

    // The organization whose sequences every test writes.
    private final UUID organizationId = UUID.randomUUID();

    // The admin who saves a prefix.
    private final User user = User.builder().id(UUID.randomUUID()).build();

    // The sequence rows with their counter and prefix upserts.
    @Mock
    private KeySequenceRepository keySequenceRepository;

    // Records each number and prefix change.
    @Mock
    private LoggingService loggingService;

    // Reads back the prefixes after an update; not used by the number and single prefix paths.
    @Mock
    private KeySequenceQueryService keySequenceQueryService;

    // Refuses a kind given twice in an update; not used by the number and single prefix paths.
    @Mock
    private KeySequenceValidator keySequenceValidator;

    // The service under test.
    private KeySequenceServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the mocked repository and logger.
     *
     * Bigger picture:
     * The service has no other collaborator, so every outcome comes from the repository's answers.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @BeforeEach
    void setUp() {
        service = new KeySequenceServiceImpl(keySequenceRepository, keySequenceQueryService, keySequenceValidator,
                loggingService);
    }

    @Nested
    @DisplayName("Numbering a new item")
    class NextNumber {

        @ParameterizedTest(name = "{0}")
        @EnumSource(KeySequenceKind.class)
        @DisplayName("A new item takes its number from the counter of its own kind, which starts with the kind's default prefix")
        void anyKind_takesTheNumberFromItsOwnCounter(KeySequenceKind kind) {
            // Arrange: the counter of this kind answers 7.
            when(keySequenceRepository.incrementAndGetCounter(organizationId, kind.name(), kind.getDefaultPrefix()))
                    .thenReturn(7);

            // Act: a create of this kind asks for its number.
            int number = service.nextNumber(organizationId, kind);

            // Assert: the number comes from the counter of this kind.
            assertThat(number).isEqualTo(7);
        }
    }

    @Nested
    @DisplayName("Saving a key prefix")
    class SetPrefix {

        @Test
        @DisplayName("A prefix save writes the new prefix for its kind and answers the saved prefix")
        void newPrefix_isSavedForItsKind() {
            // Arrange
            // The organization uses its own control prefix today.
            when(keySequenceRepository.findPrefixByOrganizationIdAndKind(organizationId, KeySequenceKind.CONTROL))
                    .thenReturn(Optional.of("CTRL"));
            // The prefix upsert saves ISMS.
            when(keySequenceRepository.upsertPrefix(organizationId, "CONTROL", "ISMS")).thenReturn("ISMS");

            // Act: an admin saves ISMS as the control prefix.
            String savedPrefix = service.setPrefix(user, organizationId, KeySequenceKind.CONTROL, "ISMS");

            // Assert: the control prefix is now ISMS.
            assertThat(savedPrefix).isEqualTo("ISMS");
        }

        @Test
        @DisplayName("A first prefix save of a kind creates its row without claiming a number, so the counter goes on")
        void firstPrefixSave_claimsNoNumber() {
            // Arrange
            // The organization has no row for vulnerabilities yet.
            when(keySequenceRepository.findPrefixByOrganizationIdAndKind(organizationId,
                    KeySequenceKind.VULNERABILITY)).thenReturn(Optional.empty());
            // The prefix upsert creates the row with SEC.
            when(keySequenceRepository.upsertPrefix(organizationId, "VULNERABILITY", "SEC")).thenReturn("SEC");

            // Act: an admin saves SEC as the vulnerability prefix.
            String savedPrefix = service.setPrefix(user, organizationId, KeySequenceKind.VULNERABILITY, "SEC");

            // Assert: the vulnerability prefix is now SEC, and no number was handed out.
            assertThat(savedPrefix).isEqualTo("SEC");
            verify(keySequenceRepository, never()).incrementAndGetCounter(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("Saving several key prefixes in one update")
    class UpdatePrefixes {

        @Test
        @DisplayName("An update checks the kinds first, saves every entry and answers the list the read returns")
        void severalEntries_areValidatedSavedAndAnsweredWithTheRead() {
            // Arrange
            KeySequencePrefixesUpdateRequest request = new KeySequencePrefixesUpdateRequest(List.of(
                    new KeySequencePrefixRequest(KeySequenceKind.CONTROL, "ISMS"),
                    new KeySequencePrefixRequest(KeySequenceKind.POLICY, "POLX")));
            when(keySequenceRepository.findPrefixByOrganizationIdAndKind(any(), any())).thenReturn(Optional.empty());
            when(keySequenceRepository.upsertPrefix(organizationId, "CONTROL", "ISMS")).thenReturn("ISMS");
            when(keySequenceRepository.upsertPrefix(organizationId, "POLICY", "POLX")).thenReturn("POLX");
            List<KeySequencePrefixResponse> readBack = List.of(new KeySequencePrefixResponse(KeySequenceKind.CONTROL, "ISMS"));
            when(keySequenceQueryService.listPrefixes(organizationId)).thenReturn(readBack);

            // Act
            List<KeySequencePrefixResponse> answer = service.updatePrefixes(user, organizationId, request);

            // Assert
            assertThat(answer).isSameAs(readBack);
            InOrder order = inOrder(keySequenceValidator, keySequenceRepository, keySequenceQueryService);
            order.verify(keySequenceValidator).ensureKindsUnique(organizationId, request);
            order.verify(keySequenceRepository).upsertPrefix(organizationId, "CONTROL", "ISMS");
            order.verify(keySequenceRepository).upsertPrefix(organizationId, "POLICY", "POLX");
            order.verify(keySequenceQueryService).listPrefixes(organizationId);
        }

        @Test
        @DisplayName("An update with a kind given twice is refused by the validator and saves nothing")
        void duplicateKind_savesNothing() {
            // Arrange
            KeySequencePrefixesUpdateRequest request = new KeySequencePrefixesUpdateRequest(List.of(
                    new KeySequencePrefixRequest(KeySequenceKind.CONTROL, "ISMS"),
                    new KeySequencePrefixRequest(KeySequenceKind.CONTROL, "CTRL")));
            org.mockito.Mockito.doThrow(new com.korur.oba.dojo.exception.internal.business.ValidationException(
                    com.korur.oba.shrine.keysequence.exception.ExceptionDomainKeySequenceError.VAL_KIND_DUPLICATE))
                    .when(keySequenceValidator).ensureKindsUnique(organizationId, request);

            // Act and assert
            org.assertj.core.api.Assertions.assertThatThrownBy(
                    () -> service.updatePrefixes(user, organizationId, request))
                    .isInstanceOf(com.korur.oba.dojo.exception.internal.business.ValidationException.class);
            verify(keySequenceRepository, never()).upsertPrefix(any(), any(), any());
        }
    }
}
