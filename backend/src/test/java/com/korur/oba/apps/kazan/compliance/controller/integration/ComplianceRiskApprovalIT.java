package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party

// 3. Java SDK
import java.time.LocalDate;

// 4. Internal
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins the approve endpoint against the migrated database: the risk owner approves a risk, which becomes APPROVED
 * today with the owner as approver and an APPROVED review in its history, and may approve it again; an administrator
 * who does not own the risk answers 403 KAZ_SEC_015, another organization's risk 404 KAZ_NOT_026, a stale version
 * 409 KAZ_STA_033 and a next review out of range 422 KAZ_VAL_098, each storing nothing. An edit of an approved
 * field sends the risk back to IN_REVIEW keeping the last approval, and an edit of the title keeps the approval.
 *
 * Bigger picture:
 * ISO/IEC 27001 6.1.3 f) asks for the risk owner's approval of the treatment plan and acceptance of the residual
 * risk, and ISO/IEC 27000 makes the owner the person accountable for the risk, so only the owner approves.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-17
 * @updated 2026-12-17
 */
@DisplayName("Approving a risk as its owner")
class ComplianceRiskApprovalIT extends AbstractComplianceRegisterIT {

    /**
     * Purpose:
     * Builds the approve endpoint of a risk.
     *
     * Bigger picture:
     * The approval is a sub-resource of the risk it approves.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param riskId the risk
     * @return the endpoint path
     */
    private static String approval(String riskId) {
        return RISKS + "/" + riskId + "/approval";
    }

    /**
     * Purpose:
     * Returns today on the business calendar, the Istanbul day the server dates approvals with.
     *
     * Bigger picture:
     * The approval day and the next review rule follow the business day.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @return today in Istanbul
     */
    private static LocalDate today() {
        return LocalDate.now(BusinessCalendar.ZONE);
    }

    /**
     * Purpose:
     * Builds an approval body with the given next review and version and a note.
     *
     * Bigger picture:
     * The cases differ in the next review and the version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param nextReviewOn the planned next review
     * @param version the risk version the approval is based on
     * @return the JSON body
     */
    private static String approvalBody(LocalDate nextReviewOn, long version) {
        return """
                {"nextReviewOn":"%s","note":"Treatment plan accepted.","version":%d}"""
                .formatted(nextReviewOn, version);
    }

    /**
     * Purpose:
     * Reads the stored version of a risk.
     *
     * Bigger picture:
     * An approval is based on the version the client read, so the cases send the stored one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param riskId the risk
     * @return the stored version
     */
    private long riskVersion(String riskId) {
        return count("SELECT version FROM kazan.compliance_risks WHERE id = ?::uuid", riskId);
    }

    /**
     * Purpose:
     * Counts the stored reviews of a risk.
     *
     * Bigger picture:
     * A refused approval must leave no row behind.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param riskId the risk
     * @return the number of reviews
     */
    private long reviewCount(String riskId) {
        return count("SELECT count(*) FROM kazan.compliance_risk_reviews WHERE risk_id = ?::uuid", riskId);
    }

    /**
     * Purpose:
     * Sends an approval as the given user in the tenant's organization.
     *
     * Bigger picture:
     * The owner, an administrator and an outsider approve through the same request.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param tenant the organization of the request
     * @param user the caller
     * @param riskId the risk
     * @param body the JSON body
     * @return the result to assert on
     * @throws Exception if the request cannot be performed
     */
    private ResultActions approveAs(Tenant tenant, User user, String riskId, String body) throws Exception {
        return mockMvc.perform(in(tenant, post(approval(riskId)), jwtOf(user), body));
    }

    /**
     * Purpose:
     * Pins that the owner's approval answers 201 with the risk APPROVED today by the owner, its review days, a
     * raised version and an APPROVED review by the owner, and that the owner may approve it again.
     *
     * Bigger picture:
     * The register shows who approved and when; re-approval at planned intervals is the reassessment 8.2 asks for.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if the request cannot be performed
     */
    @Test
    @DisplayName("The owner approves the risk today, as approver, with an APPROVED review, and may approve it again")
    void owner_approvesTheRisk() throws Exception {
        // Arrange: a draft risk owned by the tenant's OWNER member.
        Tenant tenant = newTenant();
        String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
        long version = riskVersion(risk);
        User owner = tenant.owner().getUser();
        LocalDate nextReviewOn = today().plusMonths(12);

        // Act: the owner approves.
        ResultActions approved = approveAs(tenant, owner, risk, approvalBody(nextReviewOn, version));

        // Assert: the risk is approved today by the owner, and the review is the owner's.
        approved.andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.approval").value("APPROVED"))
                .andExpect(jsonPath("$.data.approvedOn").value(today().toString()))
                .andExpect(jsonPath("$.data.approvedBy.id").value(owner.getId().toString()))
                .andExpect(jsonPath("$.data.lastReviewedOn").value(today().toString()))
                .andExpect(jsonPath("$.data.nextReviewOn").value(nextReviewOn.toString()))
                .andExpect(jsonPath("$.data.reviews.length()").value(1))
                .andExpect(jsonPath("$.data.reviews[0].outcome").value("APPROVED"))
                .andExpect(jsonPath("$.data.reviews[0].note").value("Treatment plan accepted."))
                .andExpect(jsonPath("$.data.reviews[0].createdById").value(owner.getId().toString()))
                .andExpect(jsonPath("$.data.reviews[0].reviewers[0].id").value(owner.getId().toString()));
        // The approval raised the version exactly once.
        assertThat(riskVersion(risk)).isEqualTo(version + 1);

        // Act and Assert: the owner approves the approved risk again.
        approveAs(tenant, owner, risk, approvalBody(nextReviewOn, riskVersion(risk)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.approval").value("APPROVED"))
                .andExpect(jsonPath("$.data.reviews.length()").value(2));
    }

    /**
     * Purpose:
     * Pins that an administrator who does not own the risk answers 403 KAZ_SEC_015 naming the risk and stores
     * nothing.
     *
     * Bigger picture:
     * The owner's approval is the control; no administrator gives it in the owner's place.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if the request cannot be performed
     */
    @Test
    @DisplayName("An administrator who does not own the risk is refused with 403 KAZ_SEC_015 and nothing is stored")
    void adminWhoIsNotTheOwner_isRefused() throws Exception {
        // Arrange: a risk owned by the tenant's OWNER member.
        Tenant tenant = newTenant();
        String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
        long version = riskVersion(risk);

        // Act: the admin approves.
        ResultActions approved = approveAs(tenant, tenant.admin().getUser(), risk,
                approvalBody(today().plusMonths(12), version));

        // Assert: the approval is refused naming the risk, and the risk is unchanged.
        approved.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_015"))
                .andExpect(jsonPath("$.error.errorValues.riskId").value(risk));
        assertThat(reviewCount(risk)).isZero();
        assertThat(riskVersion(risk)).isEqualTo(version);
    }

    /**
     * Purpose:
     * Pins that a risk of another organization answers 404 KAZ_NOT_026, even to the owner of a risk there.
     *
     * Bigger picture:
     * The organization comes from the header, so a risk ID of another tenant reads as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if the request cannot be performed
     */
    @Test
    @DisplayName("A risk of another organization is refused with 404 KAZ_NOT_026")
    void riskOfAnotherOrganization_isNotFound() throws Exception {
        // Arrange: a risk of one organization, and the owner of another.
        Tenant tenant = newTenant();
        String foreignRisk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
        Tenant otherTenant = newTenant();

        // Act and Assert: the other owner's approval in their own organization finds no such risk.
        approveAs(otherTenant, otherTenant.owner().getUser(), foreignRisk,
                approvalBody(today().plusMonths(12), riskVersion(foreignRisk)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_026"));
        assertThat(reviewCount(foreignRisk)).isZero();
    }

    /**
     * Purpose:
     * Pins that a stale version answers 409 KAZ_STA_033 and a next review today answers 422 KAZ_VAL_098, each
     * storing nothing.
     *
     * Bigger picture:
     * The owner approves the assessment they read and plans the next reassessment after today.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if the request cannot be performed
     */
    @Test
    @DisplayName("A stale version is refused with 409 and a next review today with 422 KAZ_VAL_098")
    void staleVersionOrNextReviewToday_isRefused() throws Exception {
        // Arrange: a risk owned by the tenant's OWNER member.
        Tenant tenant = newTenant();
        String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
        long version = riskVersion(risk);
        User owner = tenant.owner().getUser();

        // Act and Assert: an approval based on an older version is refused.
        approveAs(tenant, owner, risk, approvalBody(today().plusMonths(12), version - 1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_033"));

        // Act and Assert: an approval planning the next review today is refused naming it.
        approveAs(tenant, owner, risk, approvalBody(today(), version))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_098"))
                .andExpect(jsonPath("$.error.errorValues.nextReviewOn").value(today().toString()));
        assertThat(reviewCount(risk)).isZero();
    }

    /**
     * Purpose:
     * Pins that an edit of the title keeps the approval, and an edit of the likelihood sends the risk back to
     * IN_REVIEW keeping the day and the approver of the last approval.
     *
     * Bigger picture:
     * The owner approved one assessment; a new one waits for the owner, while wording needs no new approval.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if the request cannot be performed
     */
    @Test
    @DisplayName("A title edit keeps the approval; a likelihood edit sends the risk back to IN_REVIEW")
    void assessmentEdit_resetsTheApproval() throws Exception {
        // Arrange: a risk the owner approved.
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");
        String risk = createRisk(tenant, "Leak", asset);
        User owner = tenant.owner().getUser();
        approveAs(tenant, owner, risk, approvalBody(today().plusMonths(12), riskVersion(risk)))
                .andExpect(status().isCreated());

        // Act and Assert: the admin renames the risk, which keeps the approval.
        putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody(tenant, "Data leak", idArray(asset), "[]", "[]",
                riskVersion(risk)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.approval").value("APPROVED"));

        // Act and Assert: the admin raises the likelihood, which sends the risk back to its owner.
        String likelierBody = riskUpdateBody(tenant, "Data leak", idArray(asset), "[]", "[]", riskVersion(risk))
                .replace("\"likelihood\":4", "\"likelihood\":5");
        putAsAdmin(tenant, RISKS + "/" + risk, likelierBody)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.approval").value("IN_REVIEW"))
                .andExpect(jsonPath("$.data.approvedOn").value(today().toString()))
                .andExpect(jsonPath("$.data.approvedBy.id").value(owner.getId().toString()));
    }
}
