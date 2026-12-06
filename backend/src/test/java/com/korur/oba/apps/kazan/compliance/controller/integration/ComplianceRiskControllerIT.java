package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
 * @updated 2026-12-06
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

    /**
     * Purpose:
     * Pins that a create takes KRSK-01, stores the stripped title and score 12 (4 x 3), answers level HIGH
     * and links the asset with its criticality.
     *
     * Bigger picture:
     * The score is computed by the database from likelihood and impact, so the response and the row must agree.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void createRisk_validRequest_takesTheKeyScoreLevelAndAssets() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");

        postAsAdmin(tenant, RISKS, riskBody("  Leak  ", asset))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.key").value("KRSK-01"))
                .andExpect(jsonPath("$.data.title").value("Leak"))
                .andExpect(jsonPath("$.data.level").value("HIGH"))
                .andExpect(jsonPath("$.data.assets[0].id").value(asset))
                .andExpect(jsonPath("$.data.assets[0].criticality").value("HIGH"));

        assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE organization_id = ? AND score = 12",
                tenant.organization().getId())).isEqualTo(1);
    }

    /**
     * Purpose:
     * Pins that a risk without an asset answers 422 GEN_VAL_001.
     *
     * Bigger picture:
     * A risk is a scenario on an asset, so a risk on nothing is refused at the request level.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void createRisk_noAsset_answers422() throws Exception {
        Tenant tenant = newTenant();

        postAsAdmin(tenant, RISKS, riskBody("Leak")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    /**
     * Purpose:
     * Pins that an APPROVED risk without an approval date answers 422 KAZ_VAL_069.
     *
     * Bigger picture:
     * An approval by the risk owner must be dated, so the register shows when the treatment was accepted.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void createRisk_approvedWithoutDate_answers422() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");

        postAsAdmin(tenant, RISKS, riskBody("Leak", asset).replace("\"DRAFT\"", "\"APPROVED\""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_069"));
    }

    /**
     * Purpose:
     * Pins that an ACCEPTANCE treatment without a justification answers 422 KAZ_VAL_070.
     *
     * Bigger picture:
     * Accepting a risk instead of treating it must be justified, as ISO/IEC 27001 risk treatment expects.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void createRisk_acceptanceWithoutJustification_answers422() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");

        postAsAdmin(tenant, RISKS, riskBody("Leak", asset).replace("\"REDUCTION\"", "\"ACCEPTANCE\""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_070"));
    }

    /**
     * Purpose:
     * Pins that an update replaces every link list with the lists in the body: the asset is swapped, A.5.9 and
     * the vulnerability are linked, and a second update swaps A.5.9 for A.8.13, answers the control linked to
     * A.8.13 and drops the vulnerability, while the risk keeps KRSK-01.
     *
     * Bigger picture:
     * Each list in an update is the full new set, so the links are exactly what the client sent last, and the
     * controls of a risk are derived from its requirements on every read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void updateRisk_linkListsInTheBody_replaceEveryLinkAndKeepTheKey() throws Exception {
        Tenant tenant = newTenant();
        String oldAsset = createAsset(tenant, "AKS");
        String newAsset = createAsset(tenant, "Laptop");
        String risk = createRisk(tenant, "Leak", oldAsset);
        String a59 = requirementId(tenant, "A.5.9");
        String a813 = requirementId(tenant, "A.8.13");
        String vulnerability = createVulnerability(tenant, "Open port");
        String control = createControl(tenant, "Backups");
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/requirements"), jwtOf(tenant.admin().getUser()),
                "{\"frameworkKey\":\"ISO27001:2022\",\"requirementIds\":" + idArray(a813) + ",\"version\":0}"))
                .andExpect(status().isOk());

        putAsAdmin(tenant, RISKS + "/" + risk,
                riskUpdateBody("Leak of data", idArray(newAsset), idArray(a59), idArray(vulnerability), 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value("KRSK-01"))
                .andExpect(jsonPath("$.data.title").value("Leak of data"))
                .andExpect(jsonPath("$.data.assets.length()").value(1))
                .andExpect(jsonPath("$.data.assets[0].id").value(newAsset))
                .andExpect(jsonPath("$.data.requirements.length()").value(1))
                .andExpect(jsonPath("$.data.requirements[0].code").value("A.5.9"))
                .andExpect(jsonPath("$.data.vulnerabilities[0].id").value(vulnerability))
                .andExpect(jsonPath("$.data.vulnerabilities[0].severity").value("CRITICAL"));

        putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody("Leak of data", idArray(newAsset), idArray(a813),
                "[]", 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requirements.length()").value(1))
                .andExpect(jsonPath("$.data.requirements[0].code").value("A.8.13"))
                .andExpect(jsonPath("$.data.controls[0].id").value(control))
                .andExpect(jsonPath("$.data.vulnerabilities.length()").value(0));

        assertThat(count("SELECT count(*) FROM kazan.compliance_risk_vulnerabilities WHERE risk_id = ?::uuid", risk))
                .isZero();
    }

    /**
     * Purpose:
     * Pins that an update naming an unknown requirement ID answers 422 KAZ_VAL_068 naming only that ID, and that
     * the linked requirement stays.
     *
     * Bigger picture:
     * A risk may only name requirements of the catalogue, and a refused update must change nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void updateRisk_unknownRequirement_answers422NamingItAndKeepsTheLinks() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");
        String risk = createRisk(tenant, "Leak", asset);
        String a59 = requirementId(tenant, "A.5.9");
        String unknown = UUID.randomUUID().toString();
        putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody("Leak", idArray(asset), idArray(a59), "[]", 0))
                .andExpect(status().isOk());

        putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody("Leak", idArray(asset), idArray(a59, unknown), "[]", 1))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_068"))
                .andExpect(jsonPath("$.error.errorValues.requirementIds.length()").value(1))
                .andExpect(jsonPath("$.error.errorValues.requirementIds[0]").value(unknown));

        assertThat(count("SELECT count(*) FROM kazan.compliance_risk_requirements WHERE risk_id = ?::uuid "
                + "AND requirement_id = ?::uuid", risk, a59)).isEqualTo(1);
    }

    /**
     * Purpose:
     * Pins that a delete leaves the risk row marked deleted with its asset and vulnerability links, hides it from
     * the list, answers 404 on a later update or delete, and frees its asset for deletion.
     *
     * Bigger picture:
     * A risk an audit cited must stay retrievable in the database, so the delete is a soft delete.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void deleteRisk_hidesTheRiskAndKeepsItsRowAndLinks() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");
        String risk = createRisk(tenant, "Leak", asset);
        putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody("Leak", idArray(asset), "[]",
                idArray(createVulnerability(tenant, "Open port")), 0))
                .andExpect(status().isOk());

        mockMvc.perform(in(tenant, delete(RISKS + "/" + risk), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE id = ?::uuid AND deleted", risk))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM kazan.compliance_risk_assets WHERE risk_id = ?::uuid", risk))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM kazan.compliance_risk_vulnerabilities WHERE risk_id = ?::uuid", risk))
                .isEqualTo(1);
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
