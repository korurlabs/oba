package com.korur.oba.shrine.organization.entity;

// 1. Framework-level

// 2. Third-party
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

// 3. Java SDK
import java.util.LinkedHashSet;
import java.util.Set;

// 4. Internal
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * Join entity representing a user's membership within an organization.
 */
@Entity
@Table(name = "organization_members", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class OrganizationMember extends SoftDeleteBaseEntity {

    // Fetch: EAGER -- required by Hibernate 6 when both source and target entities use @SoftDelete.
    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    private Organization organization;

    // Fetch: EAGER -- required by Hibernate 6 when both source and target entities use @SoftDelete.
    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    // Role defining permissions inside the organization.
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "role", nullable = false)
    private OrganizationMemberRole role = OrganizationMemberRole.MEMBER;

    // Membership status used for invitations and removals.
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private OrganizationMemberStatus status = OrganizationMemberStatus.ACTIVE;

    // The GitHub account the person uses in this organization, as GitHub spells it, set by an administrator
    // of this organization. Kazan compares it with the logins GitHub reports for a pull request, so one
    // login belongs to one live member of the organization ignoring case, and an agent never holds one.
    // It lives on the membership because anyone can create an organization: what its administrator states
    // must count in that organization only.
    @Column(name = "github_login", length = 100, nullable = true)
    private String githubLogin;

    // The positions the person holds in this organization, such as CISO, set by an administrator of this
    // organization; empty while none is set. Kazan shows them next to the owner of a compliance risk and refuses
    // an INTERNAL_AUDITOR as owner or approver. They live on the membership for the same reason as the GitHub
    // login: they count in this organization only. Batch size: the positions of a whole member list load in one
    // query.
    @Builder.Default
    @BatchSize(size = 100)
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "organization_member_positions", schema = "shrine",
            joinColumns = @JoinColumn(name = "member_id", nullable = false))
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "position", nullable = false)
    private Set<OrganizationMemberPosition> positions = new LinkedHashSet<>();

}
