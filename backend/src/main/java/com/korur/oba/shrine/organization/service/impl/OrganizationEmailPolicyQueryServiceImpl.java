package com.korur.oba.shrine.organization.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.constant.service.OrganizationServiceLogConstant;
import com.korur.oba.shrine.organization.dto.response.OrganizationEmailPolicyResponse;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.mapper.OrganizationMapper;
import com.korur.oba.shrine.organization.service.OrganizationEmailPolicyQueryService;
import com.korur.oba.shrine.organization.validator.OrganizationValidator;

/**
 * Purpose:
 * Implements {@link OrganizationEmailPolicyQueryService}.
 *
 * Bigger picture:
 * Every read filters on the organization id the request was authorized for, so one organization never sees the
 * domains of another.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrganizationEmailPolicyQueryServiceImpl implements OrganizationEmailPolicyQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OrganizationEmailPolicyQueryServiceImpl.class);

    // Loads the organization, which holds the guest policy and its allowed domains, and builds the response.
    private final OrganizationValidator organizationValidator;
    private final OrganizationMapper organizationMapper;
    // Records the start and end of each read.
    private final LoggingService loggingService;

    @Override
    public OrganizationEmailPolicyResponse getPolicy(UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, OrganizationServiceLogConstant.EMAIL_POLICY_READING,
                organizationId);
        // Load the organization, which holds the guest policy and its allowed domains.
        Organization organization = organizationValidator.ensureOrganizationExists(organizationId);
        // Build the policy inside this transaction, where the lazy domain list can still be read.
        OrganizationEmailPolicyResponse policy = organizationMapper.toEmailPolicyResponse(organization);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, OrganizationServiceLogConstant.EMAIL_POLICY_READ,
                organizationId, policy.allowedDomains().size(), policy.guestPolicy());
        return policy;
    }
}
