package com.korur.oba.shrine.organization.validator.unit;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.constant.exception.OrganizationExceptionLogConstant;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationEmailDomain;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationGuestEmailPolicy;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.exception.ExceptionDomainOrganizationError;
import com.korur.oba.shrine.organization.validator.OrganizationEmailPolicyValidator;
import com.korur.oba.shrine.organization.validator.OrganizationValidator;

@ExtendWith(MockitoExtension.class)
class OrganizationEmailPolicyValidatorUnitTest {

    @Mock
    private OrganizationValidator organizationValidator;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private OrganizationEmailPolicyValidator validator;

    private final UUID organizationId = UUID.randomUUID();
    private Organization organization;

    @BeforeEach
    void setUp() {
        organization = Organization.builder().name("Acme").build();
        organization.setId(organizationId);
    }

    /** Stores the policy the organization holds: the listed domains and the guest policy. */
    private void givenPolicy(OrganizationGuestEmailPolicy guestPolicy, String... domains) {
        organization.setGuestEmailPolicy(guestPolicy);
        for (String domain : domains) {
            organization.getEmailDomains()
                    .add(OrganizationEmailDomain.builder().organizationId(organizationId).domain(domain).build());
        }
        when(organizationValidator.ensureOrganizationExists(organizationId)).thenReturn(organization);
    }

    private OrganizationMember memberHolding(OrganizationMemberRole role, String email) {
        User user = User.builder().email(email).build();
        user.setId(UUID.randomUUID());
        return OrganizationMember.builder().organization(organization).user(user).role(role).build();
    }

    @Nested
    @DisplayName("ensureDomainsListedOnce")
    class EnsureDomainsListedOnce {

        @Test
        @DisplayName("Distinct domains pass without a log")
        void distinctDomains_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureDomainsListedOnce(organizationId, List.of("korur.com", "fepatex.nl")))
                    .doesNotThrowAnyException();
            verifyNoInteractions(loggingService);
        }

        @Test
        @DisplayName("An empty list passes")
        void emptyList_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureDomainsListedOnce(organizationId, List.of()))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A domain listed twice is refused with ORG_VAL_007 and logged at info with the domain")
        void duplicateDomain_throwsOrgVal007AndLogs() {
            // Arrange
            List<String> allowedDomains = List.of("korur.com", "fepatex.nl", "korur.com");

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureDomainsListedOnce(organizationId, allowedDomains))
                    .isInstanceOfSatisfying(ValidationException.class,
                            exception -> assertThat(exception.getErrorCode()).isEqualTo("ORG_VAL_007"));
            verify(loggingService).info(any(), eq(LogLayer.VALIDATOR),
                    eq(OrganizationExceptionLogConstant.EMAIL_POLICY_DOMAIN_DUPLICATE), eq(organizationId),
                    eq("korur.com"));
        }
    }

    @Nested
    @DisplayName("ensureGuestRestrictionHasDomains")
    class EnsureGuestRestrictionHasDomains {

        @Test
        @DisplayName("ANY_DOMAIN with an empty list passes, because no domain means no rule")
        void anyDomainWithoutDomains_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureGuestRestrictionHasDomains(organizationId,
                    OrganizationGuestEmailPolicy.ANY_DOMAIN, List.of()))
                    .doesNotThrowAnyException();
            verifyNoInteractions(loggingService);
        }

        @Test
        @DisplayName("A guest restriction with a domain passes")
        void allowedDomainsWithDomain_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureGuestRestrictionHasDomains(organizationId,
                    OrganizationGuestEmailPolicy.ALLOWED_DOMAINS, List.of("korur.com")))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("ALLOWED_DOMAINS without a domain is refused with ORG_VAL_008 and logged at info")
        void allowedDomainsWithoutDomains_throwsOrgVal008AndLogs() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureGuestRestrictionHasDomains(organizationId,
                    OrganizationGuestEmailPolicy.ALLOWED_DOMAINS, List.of()))
                    .isInstanceOfSatisfying(ValidationException.class,
                            exception -> assertThat(exception.getErrorCode()).isEqualTo("ORG_VAL_008"));
            verify(loggingService).info(any(), eq(LogLayer.VALIDATOR),
                    eq(OrganizationExceptionLogConstant.EMAIL_POLICY_GUEST_POLICY_NEEDS_DOMAINS),
                    eq(organizationId), eq(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS));
        }

        @Test
        @DisplayName("NO_GUESTS without a domain is refused too")
        void noGuestsWithoutDomains_throwsOrgVal008() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureGuestRestrictionHasDomains(organizationId,
                    OrganizationGuestEmailPolicy.NO_GUESTS, List.of()))
                    .isInstanceOfSatisfying(ValidationException.class,
                            exception -> assertThat(exception.getErrorCode()).isEqualTo("ORG_VAL_008"));
        }
    }

    @Nested
    @DisplayName("ensureEmailAllowedForRole")
    class EnsureEmailAllowedForRole {

        @ParameterizedTest
        @EnumSource(OrganizationMemberRole.class)
        @DisplayName("An organization without domains admits every address in every role")
        void noDomains_everyRolePasses(OrganizationMemberRole role) {
            // Arrange
            givenPolicy(OrganizationGuestEmailPolicy.ANY_DOMAIN);

            // Act and assert
            assertThatCode(() -> validator.ensureEmailAllowedForRole(organizationId, "a@gmail.com", role))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @EnumSource(value = OrganizationMemberRole.class, names = {"MEMBER", "ADMIN", "OWNER"})
        @DisplayName("A MEMBER or higher on an allowed domain is admitted")
        void memberOrHigherOnAllowedDomain_passes(OrganizationMemberRole role) {
            // Arrange
            givenPolicy(OrganizationGuestEmailPolicy.ANY_DOMAIN, "fepatex.nl", "korur.com");

            // Act and assert
            assertThatCode(() -> validator.ensureEmailAllowedForRole(organizationId, "jan@korur.com", role))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @EnumSource(value = OrganizationMemberRole.class, names = {"MEMBER", "ADMIN", "OWNER"})
        @DisplayName("A MEMBER or higher outside the allowed domains is refused with ORG_VAL_004, under every guest policy")
        void memberOrHigherOutsideDomains_throwsOrgVal004(OrganizationMemberRole role) {
            // Arrange
            givenPolicy(OrganizationGuestEmailPolicy.ANY_DOMAIN, "korur.com");

            // Act and assert
            assertThatThrownBy(() -> validator.ensureEmailAllowedForRole(organizationId, "jan@gmail.com", role))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> assertThat(exception.getErrorCode())
                            .isEqualTo(ExceptionDomainOrganizationError.VAL_MEMBER_EMAIL_DOMAIN_NOT_ALLOWED.getCode()));
        }

        @Test
        @DisplayName("A subdomain of an allowed domain is not on the list")
        void subdomainOfAllowedDomain_throwsOrgVal004() {
            // Arrange
            givenPolicy(OrganizationGuestEmailPolicy.ANY_DOMAIN, "korur.com");

            // Act and assert
            assertThatThrownBy(() -> validator.ensureEmailAllowedForRole(organizationId, "jan@mail.korur.com",
                    OrganizationMemberRole.MEMBER))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> assertThat(exception.getErrorCode())
                            .isEqualTo("ORG_VAL_004"));
        }

        @Test
        @DisplayName("A GUEST from anywhere is admitted under ANY_DOMAIN")
        void guestUnderAnyDomain_passes() {
            // Arrange
            givenPolicy(OrganizationGuestEmailPolicy.ANY_DOMAIN, "korur.com");

            // Act and assert
            assertThatCode(() -> validator.ensureEmailAllowedForRole(organizationId, "g@gmail.com",
                    OrganizationMemberRole.GUEST)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A GUEST on an allowed domain is admitted under ALLOWED_DOMAINS")
        void guestOnAllowedDomainUnderAllowedDomains_passes() {
            // Arrange
            givenPolicy(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS, "korur.com");

            // Act and assert
            assertThatCode(() -> validator.ensureEmailAllowedForRole(organizationId, "g@korur.com",
                    OrganizationMemberRole.GUEST)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A GUEST outside the allowed domains is refused with ORG_VAL_005 under ALLOWED_DOMAINS")
        void guestOutsideDomainsUnderAllowedDomains_throwsOrgVal005() {
            // Arrange
            givenPolicy(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS, "korur.com");

            // Act and assert
            assertThatThrownBy(() -> validator.ensureEmailAllowedForRole(organizationId, "g@gmail.com",
                    OrganizationMemberRole.GUEST))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> assertThat(exception.getErrorCode())
                            .isEqualTo(ExceptionDomainOrganizationError.VAL_GUEST_EMAIL_DOMAIN_NOT_ALLOWED.getCode()));
        }

        @Test
        @DisplayName("Under NO_GUESTS a GUEST is refused with ORG_VAL_006, even on an allowed domain")
        void guestUnderNoGuests_throwsOrgVal006() {
            // Arrange
            givenPolicy(OrganizationGuestEmailPolicy.NO_GUESTS, "korur.com");

            // Act and assert
            assertThatThrownBy(() -> validator.ensureEmailAllowedForRole(organizationId, "g@korur.com",
                    OrganizationMemberRole.GUEST))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> assertThat(exception.getErrorCode())
                            .isEqualTo(ExceptionDomainOrganizationError.VAL_GUESTS_NOT_ACCEPTED.getCode()));
        }

        @Test
        @DisplayName("An upper-case address is compared in lower case")
        void upperCaseAddress_isMatchedCaseInsensitively() {
            // Arrange
            givenPolicy(OrganizationGuestEmailPolicy.ANY_DOMAIN, "korur.com");

            // Act and assert
            assertThatCode(() -> validator.ensureEmailAllowedForRole(organizationId, "Jan.DE.Vries@KORUR.COM",
                    OrganizationMemberRole.MEMBER)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An address with two @ is judged by the domain after the last one")
        void addressWithTwoAts_usesTheDomainAfterTheLastAt() {
            // Arrange
            givenPolicy(OrganizationGuestEmailPolicy.ANY_DOMAIN, "korur.com");

            // Act and assert
            assertThatThrownBy(() -> validator.ensureEmailAllowedForRole(organizationId,
                    "\"jan@korur.com\"@gmail.com", OrganizationMemberRole.MEMBER))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> assertThat(exception.getErrorCode())
                            .isEqualTo("ORG_VAL_004"));
            assertThatCode(() -> validator.ensureEmailAllowedForRole(organizationId,
                    "\"jan@gmail.com\"@korur.com", OrganizationMemberRole.MEMBER)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An address without @ matches no domain")
        void addressWithoutAt_throwsOrgVal004() {
            // Arrange
            givenPolicy(OrganizationGuestEmailPolicy.ANY_DOMAIN, "korur.com");

            // Act and assert
            assertThatThrownBy(() -> validator.ensureEmailAllowedForRole(organizationId, "korur.com",
                    OrganizationMemberRole.MEMBER))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> assertThat(exception.getErrorCode())
                            .isEqualTo("ORG_VAL_004"));
        }
    }

    @Nested
    @DisplayName("ensureRoleRaiseAllowed")
    class EnsureRoleRaiseAllowed {

        @Test
        @DisplayName("A raise of an outsider is refused with ORG_VAL_004")
        void raiseGuestToMemberOutsideDomains_throwsOrgVal004() {
            // Arrange
            givenPolicy(OrganizationGuestEmailPolicy.ANY_DOMAIN, "korur.com");
            OrganizationMember guest = memberHolding(OrganizationMemberRole.GUEST, "g@gmail.com");

            // Act and assert
            assertThatThrownBy(() -> validator.ensureRoleRaiseAllowed(organizationId, guest,
                    OrganizationMemberRole.MEMBER))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> assertThat(exception.getErrorCode())
                            .isEqualTo("ORG_VAL_004"));
        }

        @Test
        @DisplayName("A raise of a person on an allowed domain passes")
        void raiseGuestToMemberOnAllowedDomain_passes() {
            // Arrange
            givenPolicy(OrganizationGuestEmailPolicy.ANY_DOMAIN, "korur.com");
            OrganizationMember guest = memberHolding(OrganizationMemberRole.GUEST, "g@korur.com");

            // Act and assert
            assertThatCode(() -> validator.ensureRoleRaiseAllowed(organizationId, guest,
                    OrganizationMemberRole.ADMIN)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Lowering the role of an outsider passes without a check")
        void lowerOutsiderFromAdminToGuest_passesWithoutReadingThePolicy() {
            // Arrange
            OrganizationMember outsider = memberHolding(OrganizationMemberRole.ADMIN, "a@gmail.com");

            // Act
            validator.ensureRoleRaiseAllowed(organizationId, outsider, OrganizationMemberRole.GUEST);

            // Assert
            verify(organizationValidator, never()).ensureOrganizationExists(organizationId);
        }

        @Test
        @DisplayName("Keeping the same role of an outsider passes without a check")
        void sameRole_passesWithoutReadingThePolicy() {
            // Arrange
            OrganizationMember outsider = memberHolding(OrganizationMemberRole.MEMBER, "a@gmail.com");

            // Act
            validator.ensureRoleRaiseAllowed(organizationId, outsider, OrganizationMemberRole.MEMBER);

            // Assert
            verify(organizationValidator, never()).ensureOrganizationExists(organizationId);
        }
    }
}
