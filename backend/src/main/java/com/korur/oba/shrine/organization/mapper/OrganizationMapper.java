package com.korur.oba.shrine.organization.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.organization.dto.request.OrganizationUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationDetailResponse;
import com.korur.oba.shrine.organization.dto.response.OrganizationEmailPolicyResponse;
import com.korur.oba.shrine.organization.dto.response.OrganizationListResponse;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationEmailDomain;

/**
 * Maps organization entities to DTOs and applies update requests to entities.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface OrganizationMapper {

    /**
     * Applies an update request to an existing organization entity as a full update.
     * Every request field is written to the entity, so a null optional field clears the stored value.
     * The name is never null here because request validation requires it.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "guestEmailPolicy", ignore = true)
    void updateEntity(@MappingTarget Organization organization, OrganizationUpdateRequest request);

    /**
     * Maps an organization entity to a list response DTO.
     */
    OrganizationListResponse toListResponse(Organization organization);

    /**
     * Maps an organization entity to a detail response DTO.
     */
    OrganizationDetailResponse toDetailResponse(Organization organization);

    /**
     * Maps an organization and its allowed e-mail domains to the organization's e-mail rule. The domains are
     * children of the organization that the organization entity does not hold, so the caller reads them in
     * the same transaction, already in alphabetical order.
     *
     * @param organization the organization whose guest policy is shown
     * @param domains      the organization's allowed domains in alphabetical order
     * @return the e-mail rule
     */
    default OrganizationEmailPolicyResponse toEmailPolicyResponse(Organization organization,
                                                                  List<OrganizationEmailDomain> domains) {
        // The rule shows the domain names only, in the order they were read.
        List<String> allowedDomains = selectDomainNames(domains);
        return OrganizationEmailPolicyResponse.builder()
                .allowedDomains(allowedDomains)
                .guestPolicy(organization.getGuestEmailPolicy())
                .build();
    }

    private List<String> selectDomainNames(List<OrganizationEmailDomain> domains) {
        List<String> domainNames = new ArrayList<>();
        for (OrganizationEmailDomain domain : domains) {
            domainNames.add(domain.getDomain());
        }
        return domainNames;
    }
}
