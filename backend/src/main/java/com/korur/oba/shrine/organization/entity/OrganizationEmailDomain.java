package com.korur.oba.shrine.organization.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * One e-mail domain an organization allows for the people it invites, a row of
 * shrine.organization_email_domains, such as "korur.com". An organization without rows allows every domain.
 *
 * A domain is listed once per organization and stored in lower case, which the table's unique key and check
 * constraint enforce, so an address's domain is compared exactly. Deleting the organization deletes its
 * domains; a single row is deleted outright when an administrator takes the domain off the list.
 *
 * The id and the created and updated times come from {@link BaseEntity}.
 *
 * @see com.korur.oba.shrine.organization.repository.OrganizationEmailDomainRepository
 */
@Entity
@Table(name = "organization_email_domains", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class OrganizationEmailDomain extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that allows the domain, set once on create from the checked path organization and never
     * from a body.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * The domain in lower case, without the "@"; at most 253 characters, the longest a DNS name can be.
     */
    @Column(name = "domain", length = 253, nullable = false)
    private String domain;
}
