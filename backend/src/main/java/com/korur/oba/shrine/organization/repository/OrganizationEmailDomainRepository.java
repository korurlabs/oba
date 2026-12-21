package com.korur.oba.shrine.organization.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.organization.entity.OrganizationEmailDomain;

/**
 * Spring Data repository of {@link OrganizationEmailDomain}, the shrine.organization_email_domains table.
 *
 * Every lookup takes the organization, because a domain belongs to exactly one organization and is only read
 * and written within it. An organization lists a handful of domains, so the list is not paged and needs no
 * Specification.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Repository
public interface OrganizationEmailDomainRepository extends JpaRepository<OrganizationEmailDomain, UUID> {

    /**
     * Reads every allowed domain of an organization in alphabetical order, the order the rule is shown in.
     *
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization that allows the domains
     * @return the allowed domains; empty when the organization allows every domain
     */
    List<OrganizationEmailDomain> findAllByOrganizationIdOrderByDomainAsc(UUID organizationId);
}
