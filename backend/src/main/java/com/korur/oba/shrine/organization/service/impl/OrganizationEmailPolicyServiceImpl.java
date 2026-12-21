package com.korur.oba.shrine.organization.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.constant.service.OrganizationServiceLogConstant;
import com.korur.oba.shrine.organization.dto.request.OrganizationEmailPolicyUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationEmailPolicyResponse;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationEmailDomain;
import com.korur.oba.shrine.organization.enums.OrganizationGuestEmailPolicy;
import com.korur.oba.shrine.organization.exception.ExceptionDomainOrganizationError;
import com.korur.oba.shrine.organization.mapper.OrganizationMapper;
import com.korur.oba.shrine.organization.repository.OrganizationRepository;
import com.korur.oba.shrine.organization.service.OrganizationEmailPolicyService;
import com.korur.oba.shrine.organization.validator.OrganizationValidator;

/**
 * Purpose:
 * Implements {@link OrganizationEmailPolicyService}.
 *
 * Bigger picture:
 * The admin role is checked by the endpoint before this service runs. A change only replaces the stored domains
 * and the guest policy; existing members and pending invitations stay as they are.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Service
@RequiredArgsConstructor
public class OrganizationEmailPolicyServiceImpl implements OrganizationEmailPolicyService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OrganizationEmailPolicyServiceImpl.class);

    // Stores the organization, which holds the guest policy and owns its allowed domains.
    private final OrganizationRepository organizationRepository;
    // Loads the organization and builds the policy before and after the change.
    private final OrganizationValidator organizationValidator;
    private final OrganizationMapper organizationMapper;
    // Builds and stores the audit entry of the change.
    private final AuditLogMapper auditLogMapper;
    private final AuditService auditService;
    // Records the start, end and refusals of each change.
    private final LoggingService loggingService;

    @Override
    @Transactional
    public OrganizationEmailPolicyResponse updatePolicy(User actor, UUID organizationId,
            OrganizationEmailPolicyUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, OrganizationServiceLogConstant.EMAIL_POLICY_UPDATING,
                actor.getId(), organizationId, request.allowedDomains().size(), request.guestPolicy());
        // Refuse a domain listed twice before any write, so each listed domain is one stored row.
        ensureDomainsListedOnce(organizationId, request);
        // Refuse a guest restriction without domains, because an empty list means the organization has no rule.
        ensureGuestRestrictionHasDomains(organizationId, request);
        // Load the organization, which owns the domains in force, the starting point of the change.
        Organization organization = organizationValidator.ensureOrganizationExists(organizationId);
        // Keep the policy in force before the change for the audit trail.
        OrganizationEmailPolicyResponse oldPolicy = organizationMapper.toEmailPolicyResponse(organization);
        // Take the domains the new list leaves out off the organization; orphan removal deletes their rows.
        int removedCount = removeDomainsLeftOut(organization, request);
        // Add the listed domains the organization does not allow yet; a kept domain keeps its row, so a removed
        // row and an added row never share a domain and the unique key holds whatever the flush order.
        int addedCount = addMissingDomains(organization, request);
        // Save the new guest policy together with the domain changes.
        organization.setGuestEmailPolicy(request.guestPolicy());
        organizationRepository.save(organization);
        // Build the policy now in force, so the answer equals what a read returns.
        OrganizationEmailPolicyResponse newPolicy = organizationMapper.toEmailPolicyResponse(organization);
        // Record who changed the policy from what to what.
        auditService.log(auditLogMapper.toRequest(organizationId, actor.getId(),
                OrganizationServiceLogConstant.AUDIT_ACTION_EMAIL_POLICY_UPDATED,
                OrganizationServiceLogConstant.AUDIT_ENTITY_TYPE, organizationId,
                buildAuditValues(oldPolicy), buildAuditValues(newPolicy)));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, OrganizationServiceLogConstant.EMAIL_POLICY_UPDATED,
                actor.getId(), organizationId, removedCount, addedCount, newPolicy.guestPolicy());
        return newPolicy;
    }

    private void ensureDomainsListedOnce(UUID organizationId, OrganizationEmailPolicyUpdateRequest request) {
        Set<String> seenDomains = new HashSet<>();
        for (String domain : request.allowedDomains()) {
            // Set.add answers false for a domain already seen.
            if (!seenDomains.add(domain)) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                        OrganizationServiceLogConstant.EMAIL_POLICY_DOMAIN_DUPLICATE, organizationId, domain);
                throw new ValidationException(ExceptionDomainOrganizationError.VAL_EMAIL_DOMAIN_DUPLICATE);
            }
        }
    }

    private void ensureGuestRestrictionHasDomains(UUID organizationId, OrganizationEmailPolicyUpdateRequest request) {
        boolean restrictsGuests = request.guestPolicy() != OrganizationGuestEmailPolicy.ANY_DOMAIN;
        if (restrictsGuests && request.allowedDomains().isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    OrganizationServiceLogConstant.EMAIL_POLICY_GUEST_POLICY_NEEDS_DOMAINS, organizationId,
                    request.guestPolicy());
            throw new ValidationException(ExceptionDomainOrganizationError.VAL_GUEST_POLICY_NEEDS_DOMAINS);
        }
    }

    private int removeDomainsLeftOut(Organization organization, OrganizationEmailPolicyUpdateRequest request) {
        Set<String> listedDomains = new HashSet<>(request.allowedDomains());
        int removedCount = 0;
        Iterator<OrganizationEmailDomain> storedDomains = organization.getEmailDomains().iterator();
        while (storedDomains.hasNext()) {
            OrganizationEmailDomain domain = storedDomains.next();
            if (!listedDomains.contains(domain.getDomain())) {
                storedDomains.remove();
                removedCount++;
            }
        }
        return removedCount;
    }

    private int addMissingDomains(Organization organization, OrganizationEmailPolicyUpdateRequest request) {
        Set<String> storedDomains = new HashSet<>();
        for (OrganizationEmailDomain domain : organization.getEmailDomains()) {
            storedDomains.add(domain.getDomain());
        }
        int addedCount = 0;
        for (String domain : request.allowedDomains()) {
            if (!storedDomains.contains(domain)) {
                // The collection's join column is read-only, so the new row carries its organization itself.
                organization.getEmailDomains().add(OrganizationEmailDomain.builder()
                        .organizationId(organization.getId())
                        .domain(domain)
                        .build());
                addedCount++;
            }
        }
        return addedCount;
    }

    private Map<String, Object> buildAuditValues(OrganizationEmailPolicyResponse policy) {
        return Map.of(
                "allowedDomains", policy.allowedDomains(),
                "guestPolicy", policy.guestPolicy().name());
    }
}
