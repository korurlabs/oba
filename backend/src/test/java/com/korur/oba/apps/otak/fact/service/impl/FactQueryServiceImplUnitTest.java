package com.korur.oba.apps.otak.fact.service.impl;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.exception.ExceptionDomainOtakError;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;
import com.korur.oba.apps.otak.fact.mapper.FactMapper;
import com.korur.oba.apps.otak.fact.validator.FactValidator;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Tests that a read returns the valid version of a fact, and that a refused read returns nothing of it.
 *
 * Bigger picture:
 * Only the read for public content asks whether the version is public. Asking it in the other read would hide internal
 * facts from members and agents; leaving it out here would let them out of the organization.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@ExtendWith(MockitoExtension.class)
class FactQueryServiceImplUnitTest {

    private static final String KEY = "SAMPLE-KEY-A";

    private final UUID organizationId = UUID.randomUUID();
    private final Fact fact = Fact.builder().id(UUID.randomUUID()).build();

    @Mock private FactMapper factMapper;
    @Mock private FactValidator factValidator;
    @Mock private LoggingService loggingService;

    private FactQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new FactQueryServiceImpl(factMapper, factValidator, loggingService);
    }

    // The key has a fact, whose approved version has not ended and has this visibility.
    private FactVersion aValidVersion(FactVisibility visibility) {
        FactVersion version = FactVersion.builder().id(UUID.randomUUID()).fact(fact).versionNumber(1)
                .status(FactStatus.APPROVED).visibility(visibility).build();
        when(factValidator.ensureFactExists(organizationId, KEY)).thenReturn(fact);
        when(factValidator.ensureValidVersion(organizationId, fact.getId())).thenReturn(version);
        return version;
    }

    // The reader gets the version back as this answer.
    private FactVersionResponse anAnswerFor(FactVersion version) {
        FactVersionResponse versionAnswer = FactVersionResponse.builder().id(version.getId()).build();
        when(factMapper.toVersionResponse(version)).thenReturn(versionAnswer);
        return versionAnswer;
    }

    // The organization has no fact with the key.
    private NotFoundException anUnknownKeyRefusal() {
        NotFoundException refusal = new NotFoundException(ExceptionDomainOtakError.NOT_FACT_FOUND);
        when(factValidator.ensureFactExists(organizationId, KEY)).thenThrow(refusal);
        return refusal;
    }

    // The key has a fact, but none of its versions is valid today.
    private NotFoundException aNoValidVersionRefusal() {
        NotFoundException refusal = new NotFoundException(ExceptionDomainOtakError.NOT_FACT_VALID_VERSION_FOUND);
        when(factValidator.ensureFactExists(organizationId, KEY)).thenReturn(fact);
        when(factValidator.ensureValidVersion(organizationId, fact.getId())).thenThrow(refusal);
        return refusal;
    }

    @Nested
    @DisplayName("Reading the valid version of a fact")
    class GetValid {

        @Test
        @DisplayName("Members and agents get the valid version, also when it is internal")
        void internalVersion_isReturnedWithoutAskingWhetherItIsPublic() {
            // Arrange: the valid version is internal.
            FactVersion version = aValidVersion(FactVisibility.INTERNAL);
            FactVersionResponse versionAnswer = anAnswerFor(version);

            // Act: the fact is read by its key.
            FactVersionResponse answer = service.getValid(organizationId, KEY);

            // Assert: the reader gets the version, and nothing asked whether it is public.
            assertThat(answer).isSameAs(versionAnswer);
            verify(factValidator, never()).ensurePublic(any());
        }

        @Test
        @DisplayName("An unknown key is refused, and nothing is mapped")
        void unknownKey_isRefusedWithoutMapping() {
            // Arrange: the organization has no fact with the key.
            NotFoundException refusal = anUnknownKeyRefusal();
            // Act and assert: the reader gets the refusal, and no version is mapped.
            assertThatThrownBy(() -> service.getValid(organizationId, KEY)).isSameAs(refusal);
            verifyNoInteractions(factMapper);
        }

        @Test
        @DisplayName("A fact without a valid version is refused, and nothing is mapped")
        void noValidVersion_isRefusedWithoutMapping() {
            // Arrange: no version of the fact is valid today.
            NotFoundException refusal = aNoValidVersionRefusal();
            // Act and assert: the reader gets the refusal, and no version is mapped.
            assertThatThrownBy(() -> service.getValid(organizationId, KEY)).isSameAs(refusal);
            verifyNoInteractions(factMapper);
        }
    }

    @Nested
    @DisplayName("Reading the valid version of a fact for public content")
    class GetValidPublic {

        @Test
        @DisplayName("A public version is returned once it is known to be public")
        void publicVersion_isCheckedAndThenReturned() {
            // Arrange: the valid version is public.
            FactVersion version = aValidVersion(FactVisibility.PUBLIC);
            FactVersionResponse versionAnswer = anAnswerFor(version);

            // Act: the fact is read for public content.
            FactVersionResponse answer = service.getValidPublic(organizationId, KEY);

            // Assert: the reader gets the version, which was checked before it was mapped.
            assertThat(answer).isSameAs(versionAnswer);
            InOrder steps = inOrder(factValidator, factMapper);
            steps.verify(factValidator).ensurePublic(version);
            steps.verify(factMapper).toVersionResponse(version);
        }

        @Test
        @DisplayName("An internal version is refused, and nothing is mapped")
        void internalVersion_isRefusedWithoutMapping() {
            // Arrange: the valid version is internal.
            FactVersion version = aValidVersion(FactVisibility.INTERNAL);
            NotFoundException refusal = new NotFoundException(ExceptionDomainOtakError.NOT_FACT_VALID_VERSION_FOUND);
            doThrow(refusal).when(factValidator).ensurePublic(version);
            // Act and assert: the reader gets the refusal, and no version is mapped.
            assertThatThrownBy(() -> service.getValidPublic(organizationId, KEY)).isSameAs(refusal);
            verifyNoInteractions(factMapper);
        }

        @Test
        @DisplayName("An unknown key is refused, and nothing is mapped")
        void unknownKey_isRefusedWithoutMapping() {
            // Arrange: the organization has no fact with the key.
            NotFoundException refusal = anUnknownKeyRefusal();
            // Act and assert: the reader gets the refusal, and no version is mapped.
            assertThatThrownBy(() -> service.getValidPublic(organizationId, KEY)).isSameAs(refusal);
            verifyNoInteractions(factMapper);
        }

        @Test
        @DisplayName("A fact without a valid version is refused, and nothing is mapped")
        void noValidVersion_isRefusedWithoutMapping() {
            // Arrange: no version of the fact is valid today.
            NotFoundException refusal = aNoValidVersionRefusal();
            // Act and assert: the reader gets the refusal, and no version is mapped.
            assertThatThrownBy(() -> service.getValidPublic(organizationId, KEY)).isSameAs(refusal);
            verifyNoInteractions(factMapper);
        }
    }
}
