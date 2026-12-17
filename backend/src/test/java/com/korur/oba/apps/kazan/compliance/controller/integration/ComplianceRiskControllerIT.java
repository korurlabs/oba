package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * Pins the risk endpoints against the migrated database: a create takes the next number, stores the score and
 * links its assets, a create is a draft whatever approval it sends, the acceptance rule answers 422, an update replaces the asset, control and
 * vulnerability sets with the lists in its body, an unknown requirement answers 422, and a delete hides the risk
 * while its row and links stay in the database.
 *
 * Bigger picture:
 * The risk register is what an organization presents for ISO/IEC 27001 risk assessment and treatment, so every
 * risk sits on an asset, its score comes from the database, and a risk an audit cited is never lost.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
class ComplianceRiskControllerIT extends AbstractComplianceRegisterIT {

    // Endpoint of the framework requirements, seeded with ISO/IEC 27001:2022.
    private static final String REQUIREMENTS = "/kazan/compliance/requirements";

    /**
     * Purpose:
     * Creates a control that meets the given requirement through the API as the admin.
     *
     * Bigger picture:
     * A risk is treated by controls, and its requirements follow from them, so the link tests need controls that
     * meet a seeded requirement.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param tenant the organization and its members
     * @param name the control name
     * @param requirementId ID of the requirement the control meets
     * @return the control ID
     * @throws Exception if the request cannot be performed
     */
    private String aControlMeeting(Tenant tenant, String name, String requirementId) throws Exception {
        String control = createControl(tenant, name);
        putAsAdmin(tenant, CONTROLS + "/" + control, "{\"name\":\"" + name + "\",\"expected\":\"expected\","
                + "\"weight\":5,\"requirementIds\":" + idArray(requirementId) + ",\"assetIds\":[],\"version\":0}")
                .andExpect(status().isOk());
        return control;
    }

    /**
     * Purpose:
     * Looks up the ID of an ISO/IEC 27001:2022 requirement by its code through the requirement list.
     *
     * Bigger picture:
     * Requirements are seeded by the migrations, so the tests resolve their IDs instead of inserting them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @param code the requirement code, such as A.5.9
     * @return the requirement ID
     * @throws Exception if the request cannot be performed
     */
    private String requirementId(Tenant tenant, String code) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get(REQUIREMENTS + "?key=ISO27001:2022/" + code),
                jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();
        return read(result, "$.data[0].id");
    }

    /**
     * Purpose:
     * Creates a vulnerability with impact score 9.1 through the API as the member.
     *
     * Bigger picture:
     * A risk can name the vulnerabilities that make it likely, so the link tests need a real one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @param title the vulnerability title
     * @return the vulnerability ID
     * @throws Exception if the request cannot be performed
     */
    private String createVulnerability(Tenant tenant, String title) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, post("/kazan/vulnerabilities"),
                        jwtOf(tenant.member().getUser()),
                        "{\"title\":\"%s\",\"description\":\"details\",\"impactScore\":9.1}".formatted(title)))
                .andExpect(status().isCreated()).andReturn();
        return read(result, "$.data.id");
    }

    // -------------------------------------------------------------------------
    // Tests
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Creating a risk")
    class CreateRisk {

        @Test
        @DisplayName("A valid risk takes KRSK-01, a stripped title, score 12 and level HIGH, and links its asset with the asset's criticality")
        void validRisk_takesTheFirstKeyItsScoreAndItsAsset() throws Exception {
            // Arrange: a new organization with one asset.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");

            // Act: the admin creates a risk on the asset with likelihood 4, impact 3 and a padded title.
            ResultActions creation = postAsAdmin(tenant, RISKS, riskBody(tenant, "  Leak  ", asset));

            // Assert: the response carries the key, title, level and asset, and the database stored score 12.
            creation.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.key").value("KRSK-01"))
                    .andExpect(jsonPath("$.data.title").value("Leak"))
                    .andExpect(jsonPath("$.data.level").value("HIGH"))
                    .andExpect(jsonPath("$.data.assets[0].id").value(asset))
                    .andExpect(jsonPath("$.data.assets[0].criticality").value("HIGH"));
            assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE organization_id = ? AND score = 12",
                    tenant.organization().getId())).isEqualTo(1);
        }

        @Test
        @DisplayName("A risk names its owner and shows the positions of the owner's membership in list order, in the detail and the list")
        void ownedRisk_showsTheOwnerAndTheMembershipPositions() throws Exception {
            // Arrange: the tenant's OWNER holds the positions DPO and CISO and owns a new risk.
            Tenant tenant = newTenant();
            for (String position : new String[] {"DPO", "CISO"}) {
                jdbcTemplate.update("INSERT INTO shrine.organization_member_positions (member_id, position) "
                        + "VALUES (?, ?::shrine_organization_member_position_enum)", tenant.owner().getId(), position);
            }
            String ownerId = tenant.owner().getUser().getId().toString();

            // Act: the admin creates the risk.
            ResultActions creation = postAsAdmin(tenant, RISKS, riskBody(tenant, "Leak", createAsset(tenant, "AKS")));

            // Assert: the detail and the list name the owner and the positions, CISO first as the list declares.
            creation.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.owner.id").value(ownerId))
                    .andExpect(jsonPath("$.data.ownerPositions.length()").value(2))
                    .andExpect(jsonPath("$.data.ownerPositions[0]").value("CISO"))
                    .andExpect(jsonPath("$.data.ownerPositions[1]").value("DPO"));
            mockMvc.perform(in(tenant, get(RISKS), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].owner.id").value(ownerId))
                    .andExpect(jsonPath("$.data[0].ownerPositions[0]").value("CISO"))
                    .andExpect(jsonPath("$.data[0].ownerPositions[1]").value("DPO"));
        }

        @Test
        @DisplayName("An owner without positions shows an empty list of positions")
        void ownerWithoutPositions_showsAnEmptyList() throws Exception {
            // Arrange: the tenant's OWNER holds no position.
            Tenant tenant = newTenant();

            // Act and Assert: the created risk lists no positions.
            postAsAdmin(tenant, RISKS, riskBody(tenant, "Leak", createAsset(tenant, "AKS")))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.ownerPositions").isArray())
                    .andExpect(jsonPath("$.data.ownerPositions").isEmpty());
        }

        @Test
        @DisplayName("An internal auditor named as owner is refused with 422 KAZ_VAL_102 naming the owner, and no risk is stored")
        void internalAuditorOwner_isRefused() throws Exception {
            // Arrange: the tenant's OWNER is also the internal auditor.
            Tenant tenant = newTenant();
            jdbcTemplate.update("INSERT INTO shrine.organization_member_positions (member_id, position) "
                    + "VALUES (?, 'INTERNAL_AUDITOR'::shrine_organization_member_position_enum)", tenant.owner().getId());
            String asset = createAsset(tenant, "AKS");

            // Act: the admin creates a risk owned by the auditor.
            ResultActions creation = postAsAdmin(tenant, RISKS, riskBody(tenant, "Leak", asset));

            // Assert: the create is refused naming the owner, and no risk is stored.
            creation.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_102"))
                    .andExpect(jsonPath("$.error.errorValues.ownerId").value(riskOwnerId(tenant)));
            assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE organization_id = ?",
                    tenant.organization().getId())).isZero();
        }

        @Test
        @DisplayName("An owner from another organization is refused with 422 KAZ_VAL_100 naming the owner, and no risk is stored")
        void ownerOfAnotherOrganization_isRefused() throws Exception {
            // Arrange: an asset and the admin of another organization.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");
            String outsider = newTenant().admin().getUser().getId().toString();

            // Act: the admin creates a risk owned by the outsider.
            ResultActions creation = postAsAdmin(tenant, RISKS,
                    riskBody(tenant, "Leak", asset).replace(riskOwnerId(tenant), outsider));

            // Assert: the create is refused naming the owner, and no risk is stored.
            creation.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_100"))
                    .andExpect(jsonPath("$.error.errorValues.ownerId").value(outsider));
            assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE organization_id = ?",
                    tenant.organization().getId())).isZero();
        }

        @Test
        @DisplayName("A risk without an owner is refused with 422 naming the owner")
        void noOwner_isRefused() throws Exception {
            // Arrange: an asset.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");

            // Act: the admin creates a risk without an owner.
            ResultActions creation = postAsAdmin(tenant, RISKS,
                    riskBody(tenant, "Leak", asset).replace("\"ownerId\":\"" + riskOwnerId(tenant) + "\",", ""));

            // Assert: the request is refused with 422 GEN_VAL_001 naming the owner.
            creation.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.ownerId").exists());
        }

        @Test
        @DisplayName("A risk on no asset is refused with 422, because a risk is a scenario on an asset")
        void noAsset_isRefused() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin creates a risk without an asset.
            ResultActions creation = postAsAdmin(tenant, RISKS, riskBody(tenant, "Leak"));

            // Assert: the request is refused with 422 GEN_VAL_001.
            creation.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }

        @Test
        @DisplayName("A create that sends an approval gets a draft, because only the risk owner approves a risk")
        void typedApproval_isIgnoredAndTheRiskIsADraft() throws Exception {
            // Arrange: a new organization with one asset.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");
            String typedApproval = riskBody(tenant, "Leak", asset).replace("\"status\":\"OPEN\"",
                    "\"status\":\"OPEN\",\"approval\":\"APPROVED\",\"approvedOn\":\"2026-11-18\","
                            + "\"approvedBy\":\"CISO\"");

            // Act: the admin creates a risk with an approval typed into the body.
            ResultActions creation = postAsAdmin(tenant, RISKS, typedApproval);

            // Assert: the risk is created as a draft without approval data.
            creation.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.approval").value("DRAFT"))
                    .andExpect(jsonPath("$.data.approvedOn").doesNotExist())
                    .andExpect(jsonPath("$.data.approvedBy").doesNotExist());
        }

        @Test
        @DisplayName("Accepting a risk without a justification is refused with 422, as ISO/IEC 27001 risk treatment expects a reason")
        void acceptanceWithoutJustification_isRefused() throws Exception {
            // Arrange: a new organization with one asset.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");

            // Act: the admin creates a risk with the ACCEPTANCE treatment and no justification.
            ResultActions creation = postAsAdmin(tenant, RISKS,
                    riskBody(tenant, "Leak", asset).replace("\"REDUCTION\"", "\"ACCEPTANCE\""));

            // Assert: the request is refused with 422 KAZ_VAL_070.
            creation.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_070"));
        }
    }

    @Nested
    @DisplayName("Editing a risk")
    class UpdateRisk {

        @Test
        @DisplayName("An edit is refused with 422 KAZ_VAL_100 once the owner's membership is disabled, and the risk keeps its version")
        void ownerDisabled_refusesTheEdit() throws Exception {
            // Arrange: a risk of the tenant's OWNER, whose membership is then disabled.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");
            String risk = createRisk(tenant, "Leak", asset);
            jdbcTemplate.update("UPDATE shrine.organization_members SET status = 'DISABLED' WHERE id = ?",
                    tenant.owner().getId());

            // Act: the admin saves the risk without naming a new owner.
            ResultActions edit = putAsAdmin(tenant, RISKS + "/" + risk,
                    riskUpdateBody(tenant, "Leak", idArray(asset), "[]", "[]", 0));

            // Assert: the edit is refused naming the owner, and nothing changed.
            edit.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_100"))
                    .andExpect(jsonPath("$.error.errorValues.ownerId").value(riskOwnerId(tenant)));
            assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE id = ?::uuid AND version = 0",
                    risk)).isEqualTo(1);
        }

        @Test
        @DisplayName("Each link list in an edit is the full new set: assets, controls and vulnerabilities are replaced, the requirements follow the controls, and the key stays")
        void linkListsInTheEdit_replaceEveryLinkAndKeepTheKey() throws Exception {
            // Arrange
            // A new organization with two assets, a risk on the first, two controls and a vulnerability.
            Tenant tenant = newTenant();
            String oldAsset = createAsset(tenant, "AKS");
            String newAsset = createAsset(tenant, "Laptop");
            String risk = createRisk(tenant, "Leak", oldAsset);
            String backupPolicyControl = aControlMeeting(tenant, "Backup policy", requirementId(tenant, "A.5.9"));
            String backupControl = aControlMeeting(tenant, "Backups", requirementId(tenant, "A.8.13"));
            String vulnerability = createVulnerability(tenant, "Open port");

            // Act
            // The admin moves the risk to the new asset and links the policy control and the vulnerability.
            ResultActions firstEdit = putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody(tenant, "Leak of data",
                    idArray(newAsset), idArray(backupPolicyControl), idArray(vulnerability), 0));
            // The admin then swaps the policy control for the backup control and sends no vulnerability.
            ResultActions secondEdit = putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody(tenant, "Leak of data",
                    idArray(newAsset), idArray(backupControl), "[]", 1));

            // Assert
            // The first edit answers the key, the new title, the new asset, the policy control, its requirement
            // A.5.9 and the critical vulnerability.
            firstEdit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.key").value("KRSK-01"))
                    .andExpect(jsonPath("$.data.title").value("Leak of data"))
                    .andExpect(jsonPath("$.data.assets.length()").value(1))
                    .andExpect(jsonPath("$.data.assets[0].id").value(newAsset))
                    .andExpect(jsonPath("$.data.controls.length()").value(1))
                    .andExpect(jsonPath("$.data.controls[0].id").value(backupPolicyControl))
                    .andExpect(jsonPath("$.data.controlIds.length()").value(1))
                    .andExpect(jsonPath("$.data.controlIds[0]").value(backupPolicyControl))
                    .andExpect(jsonPath("$.data.requirements.length()").value(1))
                    .andExpect(jsonPath("$.data.requirements[0].code").value("A.5.9"))
                    .andExpect(jsonPath("$.data.requirementIds").doesNotExist())
                    .andExpect(jsonPath("$.data.vulnerabilities[0].id").value(vulnerability))
                    .andExpect(jsonPath("$.data.vulnerabilities[0].severity").value("CRITICAL"));
            // The second edit answers only the backup control with its requirement A.8.13, and no vulnerability.
            secondEdit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.controls.length()").value(1))
                    .andExpect(jsonPath("$.data.controls[0].id").value(backupControl))
                    .andExpect(jsonPath("$.data.requirements.length()").value(1))
                    .andExpect(jsonPath("$.data.requirements[0].code").value("A.8.13"))
                    .andExpect(jsonPath("$.data.vulnerabilities.length()").value(0));
            // The vulnerability link is gone and exactly one control link is stored.
            assertThat(count("SELECT count(*) FROM kazan.compliance_risk_vulnerabilities WHERE risk_id = ?::uuid",
                    risk)).isZero();
            assertThat(count("SELECT count(*) FROM kazan.compliance_risk_controls WHERE risk_id = ?::uuid",
                    risk)).isEqualTo(1);
        }

        @Test
        @DisplayName("Two linked controls that meet the same requirement list that requirement once, and an empty control list unlinks everything")
        void controlsMeetingTheSameRequirement_listItOnceAndEmptyListUnlinks() throws Exception {
            // Arrange: a risk and two controls that both meet A.5.9.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");
            String risk = createRisk(tenant, "Leak", asset);
            String requirement = requirementId(tenant, "A.5.9");
            String firstControl = aControlMeeting(tenant, "Backup policy", requirement);
            String secondControl = aControlMeeting(tenant, "Backup review", requirement);

            // Act: the admin links both controls, then edits again with an empty control list.
            ResultActions linked = putAsAdmin(tenant, RISKS + "/" + risk,
                    riskUpdateBody(tenant, "Leak", idArray(asset), idArray(firstControl, secondControl), "[]", 0));
            ResultActions unlinked = putAsAdmin(tenant, RISKS + "/" + risk,
                    riskUpdateBody(tenant, "Leak", idArray(asset), "[]", "[]", 1));

            // Assert: two controls but one requirement, then neither.
            linked.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.controls.length()").value(2))
                    .andExpect(jsonPath("$.data.requirements.length()").value(1))
                    .andExpect(jsonPath("$.data.requirements[0].code").value("A.5.9"));
            unlinked.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.controls.length()").value(0))
                    .andExpect(jsonPath("$.data.controlIds.length()").value(0))
                    .andExpect(jsonPath("$.data.requirements.length()").value(0));
        }

        @Test
        @DisplayName("An edit naming an unknown control or one of another organization is refused with 422 KAZ_VAL_076 naming only those IDs, and the linked control stays")
        void unknownOrForeignControl_isRefusedNamingItAndKeepsTheLinks() throws Exception {
            // Arrange
            // A risk linked to one control, an ID that does not exist and a control of another organization.
            Tenant tenant = newTenant();
            Tenant otherOrganization = newTenant();
            String asset = createAsset(tenant, "AKS");
            String risk = createRisk(tenant, "Leak", asset);
            String linkedControl = aControlMeeting(tenant, "Backup policy", requirementId(tenant, "A.5.9"));
            String unknownControl = UUID.randomUUID().toString();
            String foreignControl = createControl(otherOrganization, "Foreign control");
            putAsAdmin(tenant, RISKS + "/" + risk,
                    riskUpdateBody(tenant, "Leak", idArray(asset), idArray(linkedControl), "[]", 0))
                    .andExpect(status().isOk());

            // Act: the admin edits the risk to name the linked control, the unknown one and the foreign one.
            ResultActions edit = putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody(tenant, "Leak", idArray(asset),
                    idArray(linkedControl, unknownControl, foreignControl), "[]", 1));

            // Assert: the edit is refused naming only the two bad IDs, and the first link is still stored.
            edit.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_076"))
                    .andExpect(jsonPath("$.error.errorValues.controlIds.length()").value(2))
                    .andExpect(jsonPath("$.error.errorValues.controlIds",
                            containsInAnyOrder(unknownControl, foreignControl)));
            assertThat(count("SELECT count(*) FROM kazan.compliance_risk_controls WHERE risk_id = ?::uuid "
                    + "AND control_id = ?::uuid", risk, linkedControl)).isEqualTo(1);
        }

        @Test
        @DisplayName("An edit that still sends requirementIds instead of controlIds is refused with 422 because the control list is required")
        void editWithoutControlIds_isRefused() throws Exception {
            // Arrange: a risk and an edit body that carries the removed requirementIds list.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");
            String risk = createRisk(tenant, "Leak", asset);
            String body = riskUpdateBody(tenant, "Leak", idArray(asset), "[]", "[]", 0)
                    .replace("\"controlIds\"", "\"requirementIds\"");

            // Act: the admin sends the edit.
            ResultActions edit = putAsAdmin(tenant, RISKS + "/" + risk, body);

            // Assert: the edit is refused naming the missing control list.
            edit.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.errorValues.controlIds").exists());
        }

        @Test
        @DisplayName("Deleting a control removes its link to the risk and the requirements that came only through it")
        void deletedControl_isUnlinkedFromTheRisk() throws Exception {
            // Arrange: a risk linked to a control that meets A.5.9.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");
            String risk = createRisk(tenant, "Leak", asset);
            String control = aControlMeeting(tenant, "Backup policy", requirementId(tenant, "A.5.9"));
            putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody(tenant, "Leak", idArray(asset), idArray(control), "[]", 0))
                    .andExpect(status().isOk());

            // Act: the admin deletes the control.
            ResultActions deletion = mockMvc.perform(in(tenant, delete(CONTROLS + "/" + control),
                    jwtOf(tenant.admin().getUser()), null));

            // Assert: the link row is gone, and the risk detail shows no control and no requirement.
            deletion.andExpect(status().isOk());
            assertThat(count("SELECT count(*) FROM kazan.compliance_risk_controls WHERE risk_id = ?::uuid", risk))
                    .isZero();
            mockMvc.perform(in(tenant, get(RISKS + "/" + risk), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.controls.length()").value(0))
                    .andExpect(jsonPath("$.data.requirements.length()").value(0));
        }
    }

    @Nested
    @DisplayName("Deleting a risk")
    class DeleteRisk {

        @Test
        @DisplayName("A deleted risk is hidden and answers 404 afterwards, while its row and links stay for the audit trail and its asset is freed")
        void deletedRisk_isHiddenAndKeepsItsRowAndLinks() throws Exception {
            // Arrange: a new organization with a risk on an asset that names a vulnerability.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");
            String risk = createRisk(tenant, "Leak", asset);
            String vulnerability = createVulnerability(tenant, "Open port");
            putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody(tenant, "Leak", idArray(asset), "[]",
                    idArray(vulnerability), 0))
                    .andExpect(status().isOk());

            // Act: the admin deletes the risk.
            ResultActions deletion = mockMvc.perform(in(tenant, delete(RISKS + "/" + risk),
                    jwtOf(tenant.admin().getUser()), null));

            // Assert
            // The delete passes, and the row stays marked deleted with its asset and vulnerability links.
            deletion.andExpect(status().isOk());
            assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE id = ?::uuid AND deleted", risk))
                    .isEqualTo(1);
            assertThat(count("SELECT count(*) FROM kazan.compliance_risk_assets WHERE risk_id = ?::uuid", risk))
                    .isEqualTo(1);
            assertThat(count("SELECT count(*) FROM kazan.compliance_risk_vulnerabilities WHERE risk_id = ?::uuid",
                    risk)).isEqualTo(1);
            // The risk list no longer shows it, and a later edit or delete answers 404.
            mockMvc.perform(in(tenant, get(RISKS), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
            putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody(tenant, "Leak", idArray(asset), "[]", "[]", 1))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAZ_NOT_026"));
            mockMvc.perform(in(tenant, delete(RISKS + "/" + risk), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isNotFound());
            // A deleted risk no longer holds its asset, so the asset delete passes.
            mockMvc.perform(in(tenant, delete(ASSETS + "/" + asset), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk());
        }
    }
}
