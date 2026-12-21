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
 * The table's unique key lists a domain once per organization and its check constraint keeps it in lower case.
 * The rows are children of the organization: {@link Organization#getEmailDomains()} inserts a domain added to the
 * list and deletes one taken off it, and deleting the organization row deletes its domains.
 *
 * The id and the created and updated times come from {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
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

    // Organization that allows the domain; never changes once the row exists.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // The domain in lower case, without the "@"; at most 253 characters, the longest a DNS name can be.
    @Column(name = "domain", length = 253, nullable = false)
    private String domain;
}
