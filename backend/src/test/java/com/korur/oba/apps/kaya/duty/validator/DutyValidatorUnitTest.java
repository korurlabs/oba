package com.korur.oba.apps.kaya.duty.validator;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.repository.DutyRepository;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Proves the checks of the duty domain.
 *
 * Bigger picture:
 * Every read and write of a duty goes through these checks, so a refusal answers the same everywhere.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Duty rules")
class DutyValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID dutyId = UUID.randomUUID();

    @Mock
    private DutyRepository dutyRepository;

    // Takes the refusal logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DutyValidator dutyValidator;

    @Nested
    @DisplayName("Looking up one duty of the organization")
    class EnsureDutyExists {

        @Test
        @DisplayName("A duty of the organization is returned as stored")
        void dutyOfTheOrganization_isReturned() {
            // Arrange: the organization owns the duty.
            Duty storedDuty = Duty.builder().id(dutyId).organizationId(organizationId).build();
            when(dutyRepository.findByIdAndOrganizationId(dutyId, organizationId)).thenReturn(Optional.of(storedDuty));

            // Act: the duty is looked up.
            Duty foundDuty = dutyValidator.ensureDutyExists(organizationId, dutyId);

            // Assert: the stored duty comes back.
            assertThat(foundDuty).isSameAs(storedDuty);
        }

        @Test
        @DisplayName("A duty the organization does not have is refused as not found, without details")
        void noSuchDuty_isRefusedAsNotFound() {
            // Arrange: the organization has no duty with the id.
            when(dutyRepository.findByIdAndOrganizationId(dutyId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the lookup answers not found with the duty's own code and echoes nothing.
            assertThatThrownBy(() -> dutyValidator.ensureDutyExists(organizationId, dutyId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_001");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }
    }
}
