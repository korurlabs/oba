package com.korur.oba.shrine.organization.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.organization.dto.request.OrganizationUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationDetailResponse;
import com.korur.oba.shrine.organization.dto.response.OrganizationEmailPolicyResponse;
import com.korur.oba.shrine.organization.dto.response.OrganizationListResponse;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationEmailDomain;

/**
 * Maps organizations to the rows of the organization list, to the organization page and to the organization's
 * e-mail rule, and writes an update request onto an organization, field by field.
 *
 * The allowed e-mail domains are children of the organization, so the e-mail rule is read from
 * {@link Organization#getEmailDomains()}. The domain collection loads lazily, so the caller maps inside its
 * transaction. The mapper needs no lookups, so it injects nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
public class OrganizationMapper {

    /**
     * Writes an update request onto an organization as a full update: every request field is written, so a null
     * optional field clears the stored value. The name is never null here because request validation requires it.
     * The id, the audit times, the status, the guest e-mail policy and the e-mail domains are not part of this
     * update and stay as they are.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organization the organization to overwrite
     * @param request      the organization's new details
     */
    public void updateEntity(Organization organization, OrganizationUpdateRequest request) {
        // Overwrite the organization's details with what the administrator sent; an optional field sent empty is cleared
        organization.setName(request.name());
        organization.setDescription(request.description());
        organization.setIndustry(request.industry());
        organization.setCompanySize(request.companySize());
        organization.setCountry(request.country());
        organization.setWebsite(request.website());
    }

    /**
     * Maps an organization to a row of the organization list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organization the organization
     * @return the list row
     */
    public OrganizationListResponse toListResponse(Organization organization) {
        return OrganizationListResponse.builder()
                .id(organization.getId())
                .createdAt(organization.getCreatedAt())
                .name(organization.getName())
                .status(organization.getStatus())
                .build();
    }

    /**
     * Maps an organization to the organization page.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organization the organization
     * @return the detail
     */
    public OrganizationDetailResponse toDetailResponse(Organization organization) {
        return OrganizationDetailResponse.builder()
                .id(organization.getId())
                .createdAt(organization.getCreatedAt())
                .updatedAt(organization.getUpdatedAt())
                .name(organization.getName())
                .description(organization.getDescription())
                .industry(organization.getIndustry())
                .companySize(organization.getCompanySize())
                .country(organization.getCountry())
                .website(organization.getWebsite())
                .status(organization.getStatus())
                .build();
    }

    /**
     * Maps an organization to its e-mail rule: the domains its members need, in alphabetical order, and what its
     * guests need.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organization the organization, with its e-mail domains reachable in the current transaction
     * @return the e-mail rule; an empty domain list means every domain is allowed
     */
    public OrganizationEmailPolicyResponse toEmailPolicyResponse(Organization organization) {
        // The allowed domains by name, alphabetical, so the rule reads the same however the domains were added
        List<String> allowedDomains = selectSortedDomainNames(organization.getEmailDomains());

        return OrganizationEmailPolicyResponse.builder()
                .allowedDomains(allowedDomains)
                .guestPolicy(organization.getGuestEmailPolicy())
                .build();
    }

    private List<String> selectSortedDomainNames(List<OrganizationEmailDomain> domains) {
        List<String> domainNames = new ArrayList<>();
        for (OrganizationEmailDomain domain : domains) {
            domainNames.add(domain.getDomain());
        }
        Collections.sort(domainNames);
        return domainNames;
    }
}
