package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.constant.ExceptionConstant;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Pins the request contract of the asset, risk, evidence and control writes: every edit names the version it
 * read, a risk is created with at least one asset, a risk create and edit both need a likelihood and an impact,
 * every edit of a risk, evidence item or control carries its full link lists, and the former link endpoints
 * are gone.
 *
 * Bigger picture:
 * The version keeps two admins from overwriting each other's edit of the same asset or risk unseen, so a body
 * without it must be refused before any service runs, with 422 GEN_VAL_001 and the field name, as
 * {@link com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler} answers a missing primitive.
 * A risk is a scenario on an asset, so its create needs one. Links travel in the edit body as full replaces,
 * so a missing list would be ambiguous and is refused; the separate link endpoints were removed outright, so
 * a client still calling one gets 404 instead of a silent no-op. These checks run before the service, so they
 * hold whatever the service answers.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
class ComplianceRegisterVersionContractIT extends AbstractTenantIT {

    // Base path of the asset inventory endpoints.
    private static final String ASSETS = "/kazan/compliance/assets";

    // Base path of the risk register endpoints.
    private static final String RISKS = "/kazan/compliance/risks";

    // Base path of the evidence register endpoints.
    private static final String EVIDENCE = "/kazan/compliance/evidence";

    // Base path of the compliance endpoints; the register name and the ID follow it.
    private static final String COMPLIANCE = "/kazan/compliance/";

    /**
     * Purpose:
     * Builds a valid asset edit body, with or without the version field.
     *
     * Bigger picture:
     * Every other field is valid, so a refusal can only come from the version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param versionField the version field with its leading comma, or an empty string to leave it out
     * @return the JSON body
     */
    private static String anAssetEditBody(String versionField) {
        return "{\"name\":\"Oba backend\",\"category\":\"SOFTWARE\","
                + "\"ownerId\":\"0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b\","
                + "\"confidentiality\":\"HIGH\",\"integrity\":\"HIGH\",\"availability\":\"LOW\"" + versionField + "}";
    }

    /**
     * Purpose:
     * Builds the risk fields both the create and the edit accept, without links and version.
     *
     * Bigger picture:
     * The tests add the field they are about, so a refusal can only come from that field.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @return the JSON fields without the braces
     */
    private static String aRiskAssessment() {
        return aRiskAssessmentWithRatings("\"likelihood\":4,\"impact\":3");
    }

    /**
     * Purpose:
     * Builds the risk fields both the create and the edit accept, with the given rating fields in place of
     * the default likelihood and impact, without links and version.
     *
     * Bigger picture:
     * The rating tests leave out or null one rating while every other field stays valid, so a refusal can
     * only come from that rating.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param ratingFields the likelihood and impact fields to send, without a leading or trailing comma
     * @return the JSON fields without the braces
     */
    private static String aRiskAssessmentWithRatings(String ratingFields) {
        // The refusals under test come from the request shape, before the owner's membership is read, so any
        // owner ID will do.
        return "\"title\":\"Token leak\",\"ownerId\":\"" + UUID.randomUUID() + "\"," + ratingFields + ","
                + "\"treatment\":\"REDUCTION\",\"status\":\"OPEN\",\"approval\":\"DRAFT\"";
    }

    /**
     * Purpose:
     * Builds the three link lists of a valid risk edit: one asset, no requirements and no vulnerabilities.
     *
     * Bigger picture:
     * A risk edit must carry every link list, so the tests about another field send these to keep the refusal
     * down to that field.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @return the JSON fields with a leading comma and without the braces
     */
    private static String aRiskLinkSetWithOneAsset() {
        return ",\"assetIds\":[\"" + UUID.randomUUID() + "\"],\"controlIds\":[],\"vulnerabilityIds\":[]";
    }

    /**
     * Purpose:
     * Builds a valid edit body of the named register with one link list left out.
     *
     * Bigger picture:
     * Every other field is valid and the version is present, so a refusal can only come from the missing list.
     * A risk edit carries three lists, an evidence edit its controls and a control edit its assets.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param register the register path segment: risks, evidence or controls
     * @param missingList the name of the link list to leave out
     * @return the JSON body
     */
    private static String anEditBodyWithoutTheList(String register, String missingList) {
        String fields;
        String[] lists;
        // Each register has its own fields and link lists; pick them so the body is valid apart from the gap.
        if (register.equals("risks")) {
            fields = aRiskAssessment();
            lists = new String[] {"assetIds", "controlIds", "vulnerabilityIds"};
        } else if (register.equals("evidence")) {
            fields = "\"title\":\"Audit logs\",\"type\":\"FILE\",\"collectedAt\":\"2026-12-05\"";
            lists = new String[] {"controlIds"};
        } else {
            fields = "\"name\":\"Multi-factor sign-in\",\"expected\":\"expected\",\"weight\":5";
            lists = new String[] {"requirementIds", "assetIds"};
        }
        StringBuilder body = new StringBuilder("{").append(fields);
        // Add every list but the missing one, so the 422 names exactly that list; a risk keeps one asset because
        // its asset list may not be empty.
        for (String list : lists) {
            // Leave out the list under test; the goal is to show a missing list is refused, not read as empty.
            if (list.equals(missingList)) {
                continue;
            }
            body.append(",\"").append(list).append("\":[");
            // A risk needs at least one asset, so its asset list gets one ID; every other list may be empty.
            if (register.equals("risks") && list.equals("assetIds")) {
                body.append("\"").append(UUID.randomUUID()).append("\"");
            }
            body.append("]");
        }
        return body.append(",\"version\":0}").toString();
    }

    @Nested
    @DisplayName("Editing an asset")
    class UpdateAsset {

        @ParameterizedTest
        @ValueSource(strings = {"", ",\"version\":null"})
        @DisplayName("An asset edit that does not name the version it read is refused with 422 naming the version, so it cannot overwrite a newer change unseen")
        void editWithoutVersion_isRefusedNamingTheVersion(String versionField) throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin sends an otherwise valid asset edit without a version, or with a null one.
            ResultActions edit = mockMvc.perform(in(tenant, put(ASSETS + "/" + UUID.randomUUID()),
                    jwtOf(tenant.admin().getUser()), anAssetEditBody(versionField)));

            // Assert: the edit is refused with 422 GEN_VAL_001 naming the version.
            edit.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.version").value(ExceptionConstant.MSG_REQUIRED_VALUE));
        }
    }

    @Nested
    @DisplayName("Editing a risk")
    class UpdateRisk {

        @ParameterizedTest
        @ValueSource(strings = {"", ",\"version\":null"})
        @DisplayName("A risk edit that does not name the version it read is refused with 422 naming the version, so it cannot overwrite a newer change unseen")
        void editWithoutVersion_isRefusedNamingTheVersion(String versionField) throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin sends an otherwise valid risk edit without a version, or with a null one.
            ResultActions edit = mockMvc.perform(in(tenant, put(RISKS + "/" + UUID.randomUUID()),
                    jwtOf(tenant.admin().getUser()), "{" + aRiskAssessment() + aRiskLinkSetWithOneAsset()
                            + versionField + "}"));

            // Assert: the edit is refused with 422 GEN_VAL_001 naming the version.
            edit.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.version").value(ExceptionConstant.MSG_REQUIRED_VALUE));
        }

        @ParameterizedTest
        @ValueSource(strings = {"\"impact\":3", "\"likelihood\":null,\"impact\":3"})
        @DisplayName("A risk edit without a likelihood is refused with 422 naming it, instead of storing the likelihood as 0")
        void missingOrNullLikelihood_isRefusedNamingTheLikelihood(String ratingFields) throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin sends a risk edit with the likelihood left out or null.
            ResultActions edit = mockMvc.perform(in(tenant, put(RISKS + "/" + UUID.randomUUID()),
                    jwtOf(tenant.admin().getUser()), "{" + aRiskAssessmentWithRatings(ratingFields)
                            + aRiskLinkSetWithOneAsset() + ",\"version\":0}"));

            // Assert: the edit is refused with 422 GEN_VAL_001 naming the likelihood.
            edit.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.likelihood").value(ExceptionConstant.MSG_REQUIRED_VALUE));
        }

        @ParameterizedTest
        @ValueSource(strings = {"\"likelihood\":4", "\"likelihood\":4,\"impact\":null"})
        @DisplayName("A risk edit without an impact is refused with 422 naming it, instead of storing the impact as 0")
        void missingOrNullImpact_isRefusedNamingTheImpact(String ratingFields) throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin sends a risk edit with the impact left out or null.
            ResultActions edit = mockMvc.perform(in(tenant, put(RISKS + "/" + UUID.randomUUID()),
                    jwtOf(tenant.admin().getUser()), "{" + aRiskAssessmentWithRatings(ratingFields)
                            + aRiskLinkSetWithOneAsset() + ",\"version\":0}"));

            // Assert: the edit is refused with 422 GEN_VAL_001 naming the impact.
            edit.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.impact").value(ExceptionConstant.MSG_REQUIRED_VALUE));
        }
    }

    @Nested
    @DisplayName("Editing an evidence item")
    class UpdateEvidence {

        @ParameterizedTest
        @ValueSource(strings = {"", ",\"version\":null"})
        @DisplayName("An evidence edit that does not name the version it read is refused with 422 naming the version, so it cannot re-point the item at another proof unseen")
        void editWithoutVersion_isRefusedNamingTheVersion(String versionField) throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin sends an otherwise valid evidence edit without a version, or with a null one.
            ResultActions edit = mockMvc.perform(in(tenant, put(EVIDENCE + "/" + UUID.randomUUID()),
                    jwtOf(tenant.admin().getUser()),
                    "{\"title\":\"Audit logs\",\"type\":\"FILE\",\"collectedAt\":\"2026-12-01\",\"controlIds\":[]"
                            + versionField + "}"));

            // Assert: the edit is refused with 422 GEN_VAL_001 naming the version.
            edit.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.version").value(ExceptionConstant.MSG_REQUIRED_VALUE));
        }
    }

    @Nested
    @DisplayName("Creating a risk")
    class CreateRisk {

        @ParameterizedTest
        @ValueSource(strings = {"", ",\"assetIds\":[]", ",\"assetIds\":null"})
        @DisplayName("A risk is a scenario on an asset, so a create without an asset is refused with 422 and stores no risk")
        void withoutAssets_isRefusedAndStoresNoRisk(String assetField) throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin creates a risk without assets, with an empty list or with a null list.
            ResultActions creation = mockMvc.perform(in(tenant, post(RISKS), jwtOf(tenant.admin().getUser()),
                    "{" + aRiskAssessment() + assetField + "}"));

            // Assert: the create is refused with 422 GEN_VAL_001 naming the assets, and no risk is stored.
            creation.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.assetIds").exists());
            assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE organization_id = ?",
                    tenant.organization().getId())).isZero();
        }

        @ParameterizedTest
        @ValueSource(strings = {"\"impact\":3", "\"likelihood\":null,\"impact\":3"})
        @DisplayName("A risk create without a likelihood is refused with 422 naming it and stores no risk, so a missing value never reads as 0 and hides the risk")
        void missingOrNullLikelihood_isRefusedNamingTheLikelihood(String ratingFields) throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin creates a risk on one asset with the likelihood left out or null.
            ResultActions creation = mockMvc.perform(in(tenant, post(RISKS), jwtOf(tenant.admin().getUser()),
                    "{" + aRiskAssessmentWithRatings(ratingFields) + ",\"assetIds\":[\"" + UUID.randomUUID()
                            + "\"]}"));

            // Assert: the create is refused with 422 GEN_VAL_001 naming the likelihood, and no risk is stored.
            creation.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.likelihood").value(ExceptionConstant.MSG_REQUIRED_VALUE));
            assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE organization_id = ?",
                    tenant.organization().getId())).isZero();
        }

        @ParameterizedTest
        @ValueSource(strings = {"\"likelihood\":4", "\"likelihood\":4,\"impact\":null"})
        @DisplayName("A risk create without an impact is refused with 422 naming it and stores no risk, so a missing value never reads as 0")
        void missingOrNullImpact_isRefusedNamingTheImpact(String ratingFields) throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin creates a risk on one asset with the impact left out or null.
            ResultActions creation = mockMvc.perform(in(tenant, post(RISKS), jwtOf(tenant.admin().getUser()),
                    "{" + aRiskAssessmentWithRatings(ratingFields) + ",\"assetIds\":[\"" + UUID.randomUUID()
                            + "\"]}"));

            // Assert: the create is refused with 422 GEN_VAL_001 naming the impact, and no risk is stored.
            creation.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.impact").value(ExceptionConstant.MSG_REQUIRED_VALUE));
            assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE organization_id = ?",
                    tenant.organization().getId())).isZero();
        }
    }

    @Nested
    @DisplayName("Editing a risk, an evidence item or a control together with its link lists")
    class UpdateWithLinkLists {

        @ParameterizedTest
        @CsvSource({"risks, assetIds", "risks, controlIds", "risks, vulnerabilityIds", "evidence, controlIds",
                "controls, requirementIds", "controls, assetIds"})
        @DisplayName("Link lists are full replaces, so an edit without one of them is refused with 422 naming that list instead of reading it as empty")
        void editWithoutALinkList_isRefusedNamingTheList(String register, String missingList) throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin sends an otherwise valid edit of the register with one link list left out.
            ResultActions edit = mockMvc.perform(in(tenant, put(COMPLIANCE + register + "/" + UUID.randomUUID()),
                    jwtOf(tenant.admin().getUser()), anEditBodyWithoutTheList(register, missingList)));

            // Assert: the edit is refused with 422 GEN_VAL_001 naming the missing list.
            edit.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues." + missingList).exists());
        }
    }

    @Nested
    @DisplayName("Calling a link endpoint that was removed")
    class RemovedLinkEndpoints {

        @ParameterizedTest
        @ValueSource(strings = {"risks/{id}/assets", "risks/{id}/requirements", "risks/{id}/vulnerabilities",
                "evidence/{id}/controls", "controls/{id}/assets", "controls/{id}/requirements"})
        @DisplayName("Links travel in the edit bodies, so a client still calling a former link endpoint gets 404 instead of believing a link changed")
        void formerLinkEndpoint_answersNotFound(String linkPath) throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin calls a former link endpoint of risks, evidence or controls.
            ResultActions call = mockMvc.perform(in(tenant,
                    put(COMPLIANCE + linkPath.replace("{id}", UUID.randomUUID().toString())),
                    jwtOf(tenant.admin().getUser()), "{\"assetIds\":[],\"version\":0}"));

            // Assert: the endpoint is gone, answered with 404 GEN_NOT_001.
            call.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("GEN_NOT_001"));
        }
    }
}
