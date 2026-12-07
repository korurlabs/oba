package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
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
 * links its assets, the approval and acceptance rules answer 422, an update replaces the asset, requirement and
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
            ResultActions creation = postAsAdmin(tenant, RISKS, riskBody("  Leak  ", asset));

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
        @DisplayName("A risk on no asset is refused with 422, because a risk is a scenario on an asset")
        void noAsset_isRefused() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin creates a risk without an asset.
            ResultActions creation = postAsAdmin(tenant, RISKS, riskBody("Leak"));

            // Assert: the request is refused with 422 GEN_VAL_001.
            creation.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }

        @Test
        @DisplayName("An approved risk without an approval date is refused with 422, so the register shows when the treatment was accepted")
        void approvedWithoutDate_isRefused() throws Exception {
            // Arrange: a new organization with one asset.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");

            // Act: the admin creates an APPROVED risk without an approval date.
            ResultActions creation = postAsAdmin(tenant, RISKS,
                    riskBody("Leak", asset).replace("\"DRAFT\"", "\"APPROVED\""));

            // Assert: the request is refused with 422 KAZ_VAL_069.
            creation.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_069"));
        }

        @Test
        @DisplayName("Accepting a risk without a justification is refused with 422, as ISO/IEC 27001 risk treatment expects a reason")
        void acceptanceWithoutJustification_isRefused() throws Exception {
            // Arrange: a new organization with one asset.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");

            // Act: the admin creates a risk with the ACCEPTANCE treatment and no justification.
            ResultActions creation = postAsAdmin(tenant, RISKS,
                    riskBody("Leak", asset).replace("\"REDUCTION\"", "\"ACCEPTANCE\""));

            // Assert: the request is refused with 422 KAZ_VAL_070.
            creation.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_070"));
        }
    }

    @Nested
    @DisplayName("Editing a risk")
    class UpdateRisk {

        @Test
        @DisplayName("Each link list in an edit is the full new set: assets, requirements and vulnerabilities are replaced, the derived controls follow the requirements, and the key stays")
        void linkListsInTheEdit_replaceEveryLinkAndKeepTheKey() throws Exception {
            // Arrange
            // A new organization with two assets, a risk on the first, two requirements and a vulnerability.
            Tenant tenant = newTenant();
            String oldAsset = createAsset(tenant, "AKS");
            String newAsset = createAsset(tenant, "Laptop");
            String risk = createRisk(tenant, "Leak", oldAsset);
            String backupPolicyRequirement = requirementId(tenant, "A.5.9");
            String backupRequirement = requirementId(tenant, "A.8.13");
            String vulnerability = createVulnerability(tenant, "Open port");
            // A control linked to A.8.13, so the risk derives it once it names A.8.13.
            String control = createControl(tenant, "Backups");
            putAsAdmin(tenant, CONTROLS + "/" + control, "{\"name\":\"Backups\",\"expected\":\"expected\","
                    + "\"weight\":5,\"requirementIds\":" + idArray(backupRequirement)
                    + ",\"assetIds\":[],\"version\":0}")
                    .andExpect(status().isOk());

            // Act
            // The admin moves the risk to the new asset and links A.5.9 and the vulnerability.
            ResultActions firstEdit = putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody("Leak of data",
                    idArray(newAsset), idArray(backupPolicyRequirement), idArray(vulnerability), 0));
            // The admin then swaps A.5.9 for A.8.13 and sends no vulnerability.
            ResultActions secondEdit = putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody("Leak of data",
                    idArray(newAsset), idArray(backupRequirement), "[]", 1));

            // Assert
            // The first edit answers the key, the new title, the new asset, A.5.9 and the critical vulnerability.
            firstEdit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.key").value("KRSK-01"))
                    .andExpect(jsonPath("$.data.title").value("Leak of data"))
                    .andExpect(jsonPath("$.data.assets.length()").value(1))
                    .andExpect(jsonPath("$.data.assets[0].id").value(newAsset))
                    .andExpect(jsonPath("$.data.requirements.length()").value(1))
                    .andExpect(jsonPath("$.data.requirements[0].code").value("A.5.9"))
                    .andExpect(jsonPath("$.data.vulnerabilities[0].id").value(vulnerability))
                    .andExpect(jsonPath("$.data.vulnerabilities[0].severity").value("CRITICAL"));
            // The second edit answers only A.8.13 with its control, and no vulnerability.
            secondEdit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.requirements.length()").value(1))
                    .andExpect(jsonPath("$.data.requirements[0].code").value("A.8.13"))
                    .andExpect(jsonPath("$.data.controls[0].id").value(control))
                    .andExpect(jsonPath("$.data.vulnerabilities.length()").value(0));
            // The vulnerability link is gone from the database.
            assertThat(count("SELECT count(*) FROM kazan.compliance_risk_vulnerabilities WHERE risk_id = ?::uuid",
                    risk)).isZero();
        }

        @Test
        @DisplayName("An edit naming an unknown requirement is refused with 422 naming only that ID, and the linked requirement stays")
        void unknownRequirement_isRefusedNamingItAndKeepsTheLinks() throws Exception {
            // Arrange: a new organization with a risk linked to A.5.9, and a requirement ID that does not exist.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");
            String risk = createRisk(tenant, "Leak", asset);
            String backupPolicyRequirement = requirementId(tenant, "A.5.9");
            String unknownRequirement = UUID.randomUUID().toString();
            putAsAdmin(tenant, RISKS + "/" + risk,
                    riskUpdateBody("Leak", idArray(asset), idArray(backupPolicyRequirement), "[]", 0))
                    .andExpect(status().isOk());

            // Act: the admin edits the risk to name A.5.9 and the unknown requirement.
            ResultActions edit = putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody("Leak", idArray(asset),
                    idArray(backupPolicyRequirement, unknownRequirement), "[]", 1));

            // Assert: the edit is refused naming only the unknown ID, and the A.5.9 link is still stored.
            edit.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_068"))
                    .andExpect(jsonPath("$.error.errorValues.requirementIds.length()").value(1))
                    .andExpect(jsonPath("$.error.errorValues.requirementIds[0]").value(unknownRequirement));
            assertThat(count("SELECT count(*) FROM kazan.compliance_risk_requirements WHERE risk_id = ?::uuid "
                    + "AND requirement_id = ?::uuid", risk, backupPolicyRequirement)).isEqualTo(1);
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
            putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody("Leak", idArray(asset), "[]",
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
            putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody("Leak", idArray(asset), "[]", "[]", 1))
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
