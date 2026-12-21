package com.korur.oba.shrine.organization.validator.unit;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.constant.exception.OrganizationExceptionLogConstant;
import com.korur.oba.shrine.organization.enums.OrganizationGuestEmailPolicy;
import com.korur.oba.shrine.organization.validator.OrganizationEmailPolicyValidator;

@ExtendWith(MockitoExtension.class)
class OrganizationEmailPolicyValidatorUnitTest {

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private OrganizationEmailPolicyValidator validator;

    private final UUID organizationId = UUID.randomUUID();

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
}
