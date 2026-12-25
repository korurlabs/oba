package com.korur.oba.shrine.organization.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.constant.service.OrganizationServiceLogConstant;
import com.korur.oba.shrine.organization.dto.response.OrganizationDetailResponse;
import com.korur.oba.shrine.organization.dto.response.OrganizationListResponse;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.mapper.OrganizationMapper;
import com.korur.oba.shrine.organization.repository.OrganizationMemberRepository;
import com.korur.oba.shrine.organization.repository.OrganizationRepository;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;
import com.korur.oba.shrine.organization.validator.OrganizationValidator;

/**
 * Implements read operations for organizations, and the row lock a write takes before it counts an
 * organization's rows against a limit.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrganizationQueryServiceImpl implements OrganizationQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OrganizationQueryServiceImpl.class);

    private final OrganizationMemberRepository organizationMemberRepository;
    private final OrganizationRepository organizationRepository;
    private final OrganizationMapper organizationMapper;
    private final OrganizationValidator organizationValidator;
    private final LoggingService loggingService;

    /**
     * Retrieves organization details by id.
     */
    @Override
    public OrganizationDetailResponse getOrganization(UUID organizationId) {
        // Ensure the organization exists before mapping.
        Organization organization = organizationValidator.ensureOrganizationExists(organizationId);
        // Map entity to detail response.
        return organizationMapper.toDetailResponse(organization);
    }

    /**
     * Lists organizations for the current user.
     */
    @Override
    public List<OrganizationListResponse> listOrganizations(User user) {
        // Load all memberships for the user.
        List<OrganizationMember> memberships = organizationMemberRepository.findByUser_Id(user.getId());
        // Map organizations from memberships into list responses.
        return memberships.stream()
                .map(OrganizationMember::getOrganization)
                .map(organizationMapper::toListResponse)
                .collect(Collectors.toList());
    }

    /**
     * Retrieves the Organization entity by ID.
     * Used by other domains that need the entity for relational mappings.
     */
    @Override
    public Organization getOrganizationEntityById(UUID organizationId) {
        return organizationValidator.ensureOrganizationExists(organizationId);
    }

    @Override
    public Optional<OrganizationStatus> findOrganizationStatus(UUID organizationId) {
        return organizationRepository.findStatusById(organizationId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockOrganization(UUID organizationId) {
        // Record the start; the log context names the organization.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, OrganizationServiceLogConstant.ORG_LOCKING);
        // The lock lives as long as the caller's transaction, so it only makes sense inside one.
        organizationRepository.lockById(organizationId);
        // Record that the lock is held, so a wait on it shows between the two lines.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, OrganizationServiceLogConstant.ORG_LOCKED);
    }

    /**
     * Retrieves all organization IDs.
     * Used by scheduled tasks that need to iterate over all organizations.
     */
    @Override
    public List<UUID> getAllOrganizationIds() {
        return organizationRepository.findAll().stream()
                .map(Organization::getId)
                .collect(Collectors.toList());
    }
}
