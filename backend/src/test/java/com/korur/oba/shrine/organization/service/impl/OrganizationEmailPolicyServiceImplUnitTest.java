package com.korur.oba.shrine.organization.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.audit.dto.request.AuditLogRequest;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.dto.request.OrganizationEmailPolicyUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationEmailPolicyResponse;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationEmailDomain;
import com.korur.oba.shrine.organization.enums.OrganizationGuestEmailPolicy;
import com.korur.oba.shrine.organization.exception.ExceptionDomainOrganizationError;
import com.korur.oba.shrine.organization.mapper.OrganizationMapper;
import com.korur.oba.shrine.organization.repository.OrganizationRepository;
import com.korur.oba.shrine.organization.validator.OrganizationEmailPolicyValidator;
import com.korur.oba.shrine.organization.validator.OrganizationValidator;

@ExtendWith(MockitoExtension.class)
class OrganizationEmailPolicyServiceImplUnitTest {

    @Mock
    private OrganizationRepository organizationRepository;

    @Mock
    private OrganizationValidator organizationValidator;

    // The real mapper, so the answers prove the domains on the organization after the change.
    @Spy
    private OrganizationMapper organizationMapper = new OrganizationMapper();

    @Mock
    private OrganizationEmailPolicyValidator organizationEmailPolicyValidator;

    @Mock
    private AuditLogMapper auditLogMapper;

    @Mock
    private AuditService auditService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private OrganizationEmailPolicyServiceImpl service;

    private UUID organizationId;
    private User actor;
    private Organization organization;

    @BeforeEach
    void setUp() {
        organizationId = UUID.randomUUID();
        actor = User.builder().build();
        actor.setId(UUID.randomUUID());
        organization = Organization.builder().name("Acme").build();
        organization.setId(organizationId);
    }

    private OrganizationEmailDomain stubDomain(String domain) {
        return OrganizationEmailDomain.builder().organizationId(organizationId).domain(domain).build();
    }

    private OrganizationEmailPolicyUpdateRequest request(OrganizationGuestEmailPolicy policy, String... domains) {
        return new OrganizationEmailPolicyUpdateRequest(List.of(domains), policy);
    }

    /** Puts the stored domains and guest policy on the organization and stubs its load and the audit mapper. */
    private void stubStoredState(OrganizationGuestEmailPolicy guestPolicy, OrganizationEmailDomain... stored) {
        organization.setGuestEmailPolicy(guestPolicy);
        organization.getEmailDomains().addAll(List.of(stored));
        when(organizationValidator.ensureOrganizationExists(organizationId)).thenReturn(organization);
        when(auditLogMapper.toRequest(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new AuditLogRequest(null, null, null, null, null, null, null));
    }

    private List<String> storedDomainNames() {
        List<String> names = new ArrayList<>();
        for (OrganizationEmailDomain domain : organization.getEmailDomains()) {
            names.add(domain.getDomain());
        }
        return names;
    }

    @Nested
    @DisplayName("updatePolicy")
    class UpdatePolicy {

        @Test
        @DisplayName("The stored domains become exactly the listed ones: left-out rows go, new ones come, kept rows stay the same objects")
        void replacesDomains_removesLeftOutAndAddsNew() {
            // Arrange
            OrganizationEmailDomain kept = stubDomain("korur.com");
            OrganizationEmailDomain leftOut = stubDomain("old.com");
            stubStoredState(OrganizationGuestEmailPolicy.ANY_DOMAIN, kept, leftOut);
            OrganizationEmailPolicyUpdateRequest request =
                    request(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS, "korur.com", "fepatex.nl");

            // Act
            OrganizationEmailPolicyResponse actual = service.updatePolicy(actor, organizationId, request);

            // Assert
            assertThat(organization.getEmailDomains()).contains(kept).doesNotContain(leftOut).hasSize(2);
            assertThat(storedDomainNames()).containsExactlyInAnyOrder("korur.com", "fepatex.nl");
            for (OrganizationEmailDomain domain : organization.getEmailDomains()) {
                assertThat(domain.getOrganizationId()).isEqualTo(organizationId);
            }
            assertThat(organization.getGuestEmailPolicy()).isEqualTo(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS);
            verify(organizationRepository).save(organization);
            assertThat(actual.allowedDomains()).containsExactly("fepatex.nl", "korur.com");
            assertThat(actual.guestPolicy()).isEqualTo(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS);
        }

        @Test
        @DisplayName("The same list again keeps every stored row and adds none")
        void sameDomains_keepsStoredRows() {
            // Arrange
            OrganizationEmailDomain stored = stubDomain("korur.com");
            stubStoredState(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS, stored);

            // Act
            service.updatePolicy(actor, organizationId,
                    request(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS, "korur.com"));

            // Assert
            assertThat(organization.getEmailDomains()).containsExactly(stored);
        }

        @Test
        @DisplayName("An empty list with ANY_DOMAIN lifts the rule and removes every stored domain")
        void emptyListWithAnyDomain_removesAllStoredDomains() {
            // Arrange
            stubStoredState(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS, stubDomain("korur.com"));

            // Act
            OrganizationEmailPolicyResponse actual = service.updatePolicy(actor, organizationId,
                    request(OrganizationGuestEmailPolicy.ANY_DOMAIN));

            // Assert
            assertThat(organization.getEmailDomains()).isEmpty();
            assertThat(organization.getGuestEmailPolicy()).isEqualTo(OrganizationGuestEmailPolicy.ANY_DOMAIN);
            assertThat(actual.allowedDomains()).isEmpty();
        }

        @Test
        @DisplayName("Both policy rules are checked with the request before the organization is locked and loaded")
        void validChange_checksRulesThenLocksThenLoads() {
            // Arrange
            stubStoredState(OrganizationGuestEmailPolicy.ANY_DOMAIN);
            OrganizationEmailPolicyUpdateRequest request =
                    request(OrganizationGuestEmailPolicy.NO_GUESTS, "korur.com");

            // Act
            service.updatePolicy(actor, organizationId, request);

            // Assert
            InOrder order = inOrder(organizationEmailPolicyValidator, organizationRepository, organizationValidator);
            order.verify(organizationEmailPolicyValidator).ensureDomainsListedOnce(organizationId, List.of("korur.com"));
            order.verify(organizationEmailPolicyValidator).ensureGuestRestrictionHasDomains(organizationId,
                    OrganizationGuestEmailPolicy.NO_GUESTS, List.of("korur.com"));
            order.verify(organizationRepository).lockById(organizationId);
            order.verify(organizationValidator).ensureOrganizationExists(organizationId);
            order.verify(organizationRepository).save(organization);
        }

        @Test
        @DisplayName("A domain listed twice is refused before anything is locked, read or written")
        void duplicateDomain_throwsValidationAndWritesNothing() {
            // Arrange
            OrganizationEmailPolicyUpdateRequest request =
                    request(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS, "korur.com", "korur.com");
            doThrow(new ValidationException(ExceptionDomainOrganizationError.VAL_EMAIL_DOMAIN_DUPLICATE))
                    .when(organizationEmailPolicyValidator)
                    .ensureDomainsListedOnce(organizationId, request.allowedDomains());

            // Act and Assert
            assertThatThrownBy(() -> service.updatePolicy(actor, organizationId, request))
                    .isInstanceOfSatisfying(ValidationException.class,
                            exception -> assertThat(exception.getErrorCode()).isEqualTo("ORG_VAL_007"));
            verifyNoInteractions(organizationValidator, organizationRepository, auditService, auditLogMapper);
        }

        @Test
        @DisplayName("A guest restriction without an allowed domain is refused before anything is locked, read or written")
        void guestRestrictionWithoutDomains_throwsValidationAndWritesNothing() {
            // Arrange
            OrganizationEmailPolicyUpdateRequest request = request(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS);
            doThrow(new ValidationException(ExceptionDomainOrganizationError.VAL_GUEST_POLICY_NEEDS_DOMAINS))
                    .when(organizationEmailPolicyValidator)
                    .ensureGuestRestrictionHasDomains(organizationId, OrganizationGuestEmailPolicy.ALLOWED_DOMAINS,
                            request.allowedDomains());

            // Act and Assert
            assertThatThrownBy(() -> service.updatePolicy(actor, organizationId, request))
                    .isInstanceOfSatisfying(ValidationException.class,
                            exception -> assertThat(exception.getErrorCode()).isEqualTo("ORG_VAL_008"));
            verifyNoInteractions(organizationValidator, organizationRepository, auditService, auditLogMapper);
        }

        @Test
        @DisplayName("An unknown organization is refused and nothing is written")
        void organizationMissing_throwsNotFoundAndWritesNothing() {
            // Arrange
            when(organizationValidator.ensureOrganizationExists(organizationId)).thenThrow(new NotFoundException());
            OrganizationEmailPolicyUpdateRequest request =
                    request(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS, "korur.com");

            // Act and Assert
            assertThatThrownBy(() -> service.updatePolicy(actor, organizationId, request))
                    .isInstanceOf(NotFoundException.class);
            verify(organizationRepository, never()).save(any());
            verifyNoInteractions(auditService);
        }

        @Test
        @DisplayName("The change is audited with the actor, the organization, and the policy before and after")
        @SuppressWarnings("unchecked")
        void validChange_writesAuditWithOldAndNewValues() {
            // Arrange
            stubStoredState(OrganizationGuestEmailPolicy.ANY_DOMAIN);
            ArgumentCaptor<Map<String, Object>> oldValues = ArgumentCaptor.forClass(Map.class);
            ArgumentCaptor<Map<String, Object>> newValues = ArgumentCaptor.forClass(Map.class);

            // Act
            service.updatePolicy(actor, organizationId, request(OrganizationGuestEmailPolicy.NO_GUESTS, "korur.com"));

            // Assert
            verify(auditLogMapper).toRequest(eq(organizationId), eq(actor.getId()), eq("EMAIL_POLICY_UPDATED"),
                    eq("Organization"), eq(organizationId), oldValues.capture(), newValues.capture());
            assertThat(oldValues.getValue()).containsEntry("allowedDomains", List.of())
                    .containsEntry("guestPolicy", "ANY_DOMAIN");
            assertThat(newValues.getValue()).containsEntry("allowedDomains", List.of("korur.com"))
                    .containsEntry("guestPolicy", "NO_GUESTS");
            verify(auditService).log(any(AuditLogRequest.class));
        }
    }
}
