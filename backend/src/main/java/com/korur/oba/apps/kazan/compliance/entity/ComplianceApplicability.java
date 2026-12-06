package com.korur.oba.apps.kazan.compliance.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Records whether one requirement applies to one organization, with the
 * justification a Statement of Applicability needs when it does not.
 *
 * Bigger picture:
 * No row reads as applicable with no justification. A requirement that does not
 * apply needs a justification, which a check constraint enforces. Organization and
 * requirement are unique together: every save goes through the one upsert
 * {@link com.korur.oba.apps.kazan.compliance.repository.ComplianceApplicabilityRepository#upsert},
 * which inserts the first row and updates it later. It is never deleted through the API, so
 * updatedBy and updatedAt show who decided last also after a requirement is set
 * back to applicable. The requirement is LAZY because reads key rows by requirement
 * ID, which the proxy gives without loading the requirement.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Entity
@Table(name = "compliance_applicabilities", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceApplicability extends BaseEntity {

    // -------------Atts-----------//

    // Organization the decision belongs to, set once from the request's checked organization.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // The organization's decision; false takes the requirement out of readiness.
    @Column(name = "applicable", nullable = false)
    private boolean applicable;

    // Required when the requirement does not apply; null otherwise or when none was given.
    @Column(name = "justification", length = ComplianceFrameworkConstant.JUSTIFICATION_MAX_LENGTH, nullable = true)
    private String justification;

    // -------------Relations-----------//

    // Requirement the decision is about; LAZY, since reads only need its ID.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requirement_id", nullable = false, updatable = false)
    private ComplianceRequirement requirement;

    // The member who created the row; null once that user is deleted.
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "created_by_id", nullable = true, updatable = false)
    private User createdBy;

    // The member who saved the row last; null once that user is deleted.
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "updated_by_id", nullable = true)
    private User updatedBy;
}
