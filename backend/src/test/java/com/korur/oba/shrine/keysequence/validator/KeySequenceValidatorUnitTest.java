package com.korur.oba.shrine.keysequence.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.keysequence.dto.request.KeySequencePrefixRequest;
import com.korur.oba.shrine.keysequence.dto.request.KeySequencePrefixesUpdateRequest;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.exception.ExceptionDomainKeySequenceError;

/**
 * Purpose:
 * Pins the check that one prefix update names each key kind at most once.
 *
 * Bigger picture:
 * With a kind given twice the saved prefix would depend on the order of the list, so the update is refused with
 * KSQ_VAL_001 before anything is written.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Key sequence validator")
class KeySequenceValidatorUnitTest {

    // The organization of the request.
    private final UUID organizationId = UUID.randomUUID();

    // Records each refused update.
    @Mock
    private LoggingService loggingService;

    // The validator under test.
    private KeySequenceValidator validator;

    @BeforeEach
    void setUp() {
        validator = new KeySequenceValidator(loggingService);
    }

    private static KeySequencePrefixesUpdateRequest request(KeySequencePrefixRequest... entries) {
        List<KeySequencePrefixRequest> list = new ArrayList<>();
        for (KeySequencePrefixRequest entry : entries) {
            list.add(entry);
        }
        return new KeySequencePrefixesUpdateRequest(list);
    }

    @Test
    @DisplayName("ensureKindsUnique accepts an update that names every kind once")
    void ensureKindsUnique_everyKindOnce_doesNotThrow() {
        // Arrange
        KeySequencePrefixesUpdateRequest request = request(
                new KeySequencePrefixRequest(KeySequenceKind.CONTROL, "ISMS"),
                new KeySequencePrefixRequest(KeySequenceKind.POLICY, "POLX"));

        // Act and assert
        assertThatCode(() -> validator.ensureKindsUnique(organizationId, request)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("ensureKindsUnique refuses a kind given twice with KSQ_VAL_001 and names the kind")
    void ensureKindsUnique_sameKindTwice_throwsDuplicateKindWithTheKind() {
        // Arrange
        KeySequencePrefixesUpdateRequest request = request(
                new KeySequencePrefixRequest(KeySequenceKind.CONTROL, "ISMS"),
                new KeySequencePrefixRequest(KeySequenceKind.POLICY, "POLX"),
                new KeySequencePrefixRequest(KeySequenceKind.CONTROL, "CTRL"));

        // Act and assert
        assertThatThrownBy(() -> validator.ensureKindsUnique(organizationId, request))
                .isInstanceOfSatisfying(ValidationException.class, thrown -> {
                    assertThat(thrown.getErrorCode()).isEqualTo(ExceptionDomainKeySequenceError.VAL_KIND_DUPLICATE.getCode());
                    assertThat(thrown.getErrorValues()).containsEntry("kind", KeySequenceKind.CONTROL);
                });
    }
}
