package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * Purpose:
 * Unit tests of the owner rule of {@link DeviceValidator}: only an active person with an ACTIVE
 * membership of the device's organization may own a Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Device rules")
class DeviceValidatorUnitTest {

    // The organization of the device.
    private final UUID organizationId = UUID.randomUUID();

    // The user an admin names as the owner.
    private final UUID userId = UUID.randomUUID();

    // Unused by the owner rule.
    @Mock
    private DeviceRepository deviceRepository;

    // Unused by the owner rule.
    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    // Unused by the owner rule.
    @Mock
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;

    // Holds the profiles the profile rule looks up.
    @Mock
    private DeviceProfileRepository deviceProfileRepository;

    // Takes the refusal log.
    @Mock
    private LoggingService loggingService;

    // The validator under test.
    private DeviceValidator validator;

    /**
     * Purpose:
     * Builds the validator over the mocked repositories.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        validator = new DeviceValidator(deviceRepository, deviceEnrollmentRepository, deviceEnrollmentRequestRepository,
                deviceProfileRepository, loggingService);
    }

    /**
     * Purpose:
     * A membership of the organization in the given states.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param memberStatus the membership status
     * @param kind         whether the user is a person or an agent
     * @param userStatus   the user's own status
     * @return the membership
     */
    private OrganizationMember aMember(OrganizationMemberStatus memberStatus, UserKind kind, UserStatus userStatus) {
        User user = User.builder().id(userId).kind(kind).status(userStatus).build();
        return OrganizationMember.builder().user(user).status(memberStatus).build();
    }

    /**
     * Purpose:
     * Asserts the owner rule refuses the membership with 404 DEV_NOT_002.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param member the membership, or null when there is none
     */
    private void assertRefused(OrganizationMember member) {
        assertThatThrownBy(() -> validator.ensureOwnerIsActivePerson(organizationId, userId, member))
                .isInstanceOf(NotFoundException.class)
                .hasFieldOrPropertyWithValue("errorCode",
                        ExceptionDomainDeviceError.NOT_DEVICE_OWNER_FOUND.getCode());
    }

    /**
     * Purpose:
     * Who may own a Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("ensureOwnerIsActivePerson")
    class EnsureOwnerIsActivePerson {

        /**
         * Purpose:
         * An active person with an ACTIVE membership is accepted.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An active person of the organization is accepted")
        void activePerson_isAccepted() {
            // Arrange
            OrganizationMember member = aMember(OrganizationMemberStatus.ACTIVE, UserKind.HUMAN, UserStatus.ACTIVE);

            // Act and Assert
            assertThatCode(() -> validator.ensureOwnerIsActivePerson(organizationId, userId, member))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * A user without a membership of the organization is refused like an unknown one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A user without a membership is refused with DEV_NOT_002")
        void noMembership_isRefused() {
            // Act and Assert
            assertRefused(null);
        }

        /**
         * Purpose:
         * A disabled membership is refused.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A disabled membership is refused with DEV_NOT_002")
        void disabledMembership_isRefused() {
            // Act and Assert
            assertRefused(aMember(OrganizationMemberStatus.DISABLED, UserKind.HUMAN, UserStatus.ACTIVE));
        }

        /**
         * Purpose:
         * An agent never owns a Mac, because findings must reach a person.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An agent is refused with DEV_NOT_002")
        void agent_isRefused() {
            // Act and Assert
            assertRefused(aMember(OrganizationMemberStatus.ACTIVE, UserKind.AGENT, UserStatus.ACTIVE));
        }

        /**
         * Purpose:
         * A disabled user is refused even with an ACTIVE membership.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A disabled user is refused with DEV_NOT_002")
        void disabledUser_isRefused() {
            // Act and Assert
            assertRefused(aMember(OrganizationMemberStatus.ACTIVE, UserKind.HUMAN, UserStatus.DISABLED));
        }
    }

    @Nested
    @DisplayName("ensureProfileExists")
    class EnsureProfileExists {

        @Test
        @DisplayName("A profile of the organization is returned")
        void profileOfTheOrganization_isReturned() {
            // Arrange: the organization has the profile.
            DeviceProfile profile = DeviceProfile.builder().organizationId(organizationId).build();
            UUID profileId = UUID.randomUUID();
            when(deviceProfileRepository.findByIdAndOrganizationId(profileId, organizationId))
                    .thenReturn(Optional.of(profile));

            // Act: the profile is checked.
            DeviceProfile checkedProfile = validator.ensureProfileExists(organizationId, profileId);

            // Assert: the stored profile comes back.
            assertThat(checkedProfile).isSameAs(profile);
        }

        @Test
        @DisplayName("A profile the organization does not have is refused with DEV_NOT_004")
        void profileOfAnotherOrganization_isRefused() {
            // Arrange: the organization has no profile with the id.
            UUID profileId = UUID.randomUUID();
            when(deviceProfileRepository.findByIdAndOrganizationId(profileId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the check refuses with the profile's not-found code.
            assertThatThrownBy(() -> validator.ensureProfileExists(organizationId, profileId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "DEV_NOT_004");
        }
    }
}
