package com.korur.oba.shrine.keysequence.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.keysequence.dto.response.KeySequencePrefixResponse;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.mapper.KeySequenceMapper;
import com.korur.oba.shrine.keysequence.repository.KeySequenceRepository;

/**
 * Purpose:
 * Pins the key prefix read: the saved prefix of the organization and kind wins, and an organization that never saved
 * one reads the kind's default.
 *
 * Bigger picture:
 * Every create joins this prefix with its number into the key, so a missing row must still give the documented
 * default, such as KCTL for controls or KVE for vulnerabilities.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Key prefix reads")
class KeySequenceQueryServiceImplUnitTest {

    // The organization whose prefixes every test reads.
    private final UUID organizationId = UUID.randomUUID();

    // The sequence rows with their prefix read.
    @Mock
    private KeySequenceRepository keySequenceRepository;

    // Records each read.
    @Mock
    private LoggingService loggingService;

    // Shapes the prefix list entries; not used by the single prefix read.
    @Mock
    private KeySequenceMapper keySequenceMapper;

    // The service under test.
    private KeySequenceQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the mocked repository and logger.
     *
     * Bigger picture:
     * The service has no other collaborator, so every outcome comes from the repository's answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @BeforeEach
    void setUp() {
        service = new KeySequenceQueryServiceImpl(keySequenceRepository, keySequenceMapper, loggingService);
    }

    @Nested
    @DisplayName("Reading the prefix of new keys")
    class GetPrefix {

        @Test
        @DisplayName("An organization that saved a prefix for a kind reads its own prefix")
        void savedPrefix_isRead() {
            // Arrange: the organization saved ISMS as its control prefix.
            when(keySequenceRepository.findPrefixByOrganizationIdAndKind(organizationId, KeySequenceKind.CONTROL))
                    .thenReturn(Optional.of("ISMS"));

            // Act: a control create asks for the prefix.
            String controlPrefix = service.getPrefix(organizationId, KeySequenceKind.CONTROL);

            // Assert: the saved prefix is used.
            assertThat(controlPrefix).isEqualTo("ISMS");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "CONTROL, KCTL",
                "ASSET, KAST",
                "RISK, KRSK",
                "EVIDENCE, KEVD",
                "POLICY, KPOL",
                "VULNERABILITY, KVE",
                "PLAYBOOK, KPBK",
                "DRILL, KDRL"
        })
        @DisplayName("An organization that never saved a prefix for a kind reads the kind's default prefix")
        void noSavedPrefix_readsTheDefaultOfTheKind(KeySequenceKind kind, String defaultPrefix) {
            // Arrange: the organization has no row for the kind.
            when(keySequenceRepository.findPrefixByOrganizationIdAndKind(organizationId, kind))
                    .thenReturn(Optional.empty());

            // Act: a create of the kind asks for the prefix.
            String prefix = service.getPrefix(organizationId, kind);

            // Assert: the default prefix of the kind is used.
            assertThat(prefix).isEqualTo(defaultPrefix);
        }
    }

    @Nested
    @DisplayName("Listing the prefixes of every kind")
    class ListPrefixes {

        @Test
        @DisplayName("The list holds every kind in enum order, a saved prefix for its kind and the default for the rest")
        void listPrefixes_everyKindInEnumOrder_savedOrDefault() {
            // Arrange: only the policy kind has a saved prefix.
            when(keySequenceRepository.findPrefixByOrganizationIdAndKind(org.mockito.ArgumentMatchers.eq(organizationId),
                    org.mockito.ArgumentMatchers.any())).thenReturn(Optional.empty());
            when(keySequenceRepository.findPrefixByOrganizationIdAndKind(organizationId, KeySequenceKind.POLICY))
                    .thenReturn(Optional.of("POLX"));
            when(keySequenceMapper.toPrefixResponse(org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.anyString())).thenAnswer(call -> new KeySequencePrefixResponse(
                            call.getArgument(0), call.getArgument(1)));

            // Act
            List<KeySequencePrefixResponse> prefixes = service.listPrefixes(organizationId);

            // Assert
            assertThat(prefixes).extracting(KeySequencePrefixResponse::kind)
                    .containsExactly(KeySequenceKind.values());
            assertThat(prefixes).extracting(KeySequencePrefixResponse::prefix)
                    .containsExactly("KCTL", "KAST", "KRSK", "KEVD", "POLX", "KVE", "KPBK", "KDRL");
        }
    }
}
