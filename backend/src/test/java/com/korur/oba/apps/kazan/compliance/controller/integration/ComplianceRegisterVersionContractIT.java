package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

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
 * @updated 2026-12-06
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
     * @updated 2026-12-06
     * @param versionField the version field with its leading comma, or an empty string to leave it out
     * @return the JSON body
     */
    private static String assetUpdateBody(String versionField) {
        return "{\"name\":\"Oba backend\",\"category\":\"SOFTWARE\",\"ownerRole\":\"CTO\","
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
     * @updated 2026-12-06
     * @return the JSON fields without the braces
     */
    private static String riskFields() {
        return riskFieldsWithRatings("\"likelihood\":4,\"impact\":3");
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
     * @updated 2026-12-06
     * @param ratingFields the likelihood and impact fields to send, without a leading or trailing comma
     * @return the JSON fields without the braces
     */
    private static String riskFieldsWithRatings(String ratingFields) {
        return "\"title\":\"Token leak\",\"ownerRole\":\"CISO\"," + ratingFields + ","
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
     * @updated 2026-12-06
     * @return the JSON fields with a leading comma and without the braces
     */
    private static String riskLinkFields() {
        return ",\"assetIds\":[\"" + UUID.randomUUID() + "\"],\"requirementIds\":[],\"vulnerabilityIds\":[]";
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
     * @updated 2026-12-06
     * @param register the register path segment: risks, evidence or controls
     * @param missingList the name of the link list to leave out
     * @return the JSON body
     */
    private static String updateBodyWithout(String register, String missingList) {
        String fields;
        String[] lists;
        // Each register has its own fields and link lists; pick them so the body is valid apart from the gap.
        if (register.equals("risks")) {
            fields = riskFields();
            lists = new String[] {"assetIds", "requirementIds", "vulnerabilityIds"};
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

    /**
     * Purpose:
     * Checks that an asset edit without a version, or with a null one, is refused with 422 naming the field.
     *
     * Bigger picture:
     * An edit that does not say which version it is based on could overwrite a newer change unseen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param versionField the version field to send, empty for none
     * @throws Exception when a request cannot be performed or its body read
     */
    @ParameterizedTest
    @ValueSource(strings = {"", ",\"version\":null"})
    void updateAsset_withoutVersion_answers422NamingTheVersion(String versionField) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(ASSETS + "/" + UUID.randomUUID()), jwtOf(tenant.admin().getUser()),
                        assetUpdateBody(versionField)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.version").value(ExceptionConstant.MSG_REQUIRED_VALUE));
    }

    /**
     * Purpose:
     * Checks that a risk edit without a version, or with a null one, is refused with 422 naming the field.
     *
     * Bigger picture:
     * An edit that does not say which version it is based on could overwrite a newer change unseen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param versionField the version field to send, empty for none
     * @throws Exception when a request cannot be performed or its body read
     */
    @ParameterizedTest
    @ValueSource(strings = {"", ",\"version\":null"})
    void updateRisk_withoutVersion_answers422NamingTheVersion(String versionField) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(RISKS + "/" + UUID.randomUUID()), jwtOf(tenant.admin().getUser()),
                        "{" + riskFields() + riskLinkFields() + versionField + "}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.version").value(ExceptionConstant.MSG_REQUIRED_VALUE));
    }

    /**
     * Purpose:
     * Checks that the former link endpoints of risks, evidence and controls answer 404 GEN_NOT_001.
     *
     * Bigger picture:
     * The links now travel in the edit bodies; the old endpoints were removed outright, so a client still calling
     * one learns it at once instead of believing a link changed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param linkPath the removed link path below the compliance base, with the ID placeholder
     * @throws Exception when a request cannot be performed or its body read
     */
    @ParameterizedTest
    @ValueSource(strings = {"risks/{id}/assets", "risks/{id}/requirements", "risks/{id}/vulnerabilities",
            "evidence/{id}/controls", "controls/{id}/assets", "controls/{id}/requirements"})
    void removedLinkEndpoints_answer404(String linkPath) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(COMPLIANCE + linkPath.replace("{id}", UUID.randomUUID().toString())),
                        jwtOf(tenant.admin().getUser()), "{\"assetIds\":[],\"version\":0}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("GEN_NOT_001"));
    }

    /**
     * Purpose:
     * Checks that an edit of a risk, evidence item or control without one of its link lists is refused with 422
     * GEN_VAL_001 naming that list.
     *
     * Bigger picture:
     * The lists are full replaces, so an empty list unlinks everything; a missing list would be ambiguous, and
     * reading it as empty would drop links the client never meant to touch.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param register the register path segment: risks, evidence or controls
     * @param missingList the link list left out of the body
     * @throws Exception when a request cannot be performed or its body read
     */
    @ParameterizedTest
    @CsvSource({"risks, assetIds", "risks, requirementIds", "risks, vulnerabilityIds", "evidence, controlIds",
            "controls, requirementIds", "controls, assetIds"})
    void update_withoutLinkList_answers422NamingTheList(String register, String missingList) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(COMPLIANCE + register + "/" + UUID.randomUUID()),
                        jwtOf(tenant.admin().getUser()), updateBodyWithout(register, missingList)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues." + missingList).exists());
    }

    /**
     * Purpose:
     * Checks that an evidence edit without a version, or with a null one, is refused with 422 naming the field.
     *
     * Bigger picture:
     * An edit that does not say which version it is based on could re-point the item at another proof unseen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param versionField the version field to send, empty for none
     * @throws Exception when a request cannot be performed or its body read
     */
    @ParameterizedTest
    @ValueSource(strings = {"", ",\"version\":null"})
    void updateEvidence_withoutVersion_answers422NamingTheVersion(String versionField) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(EVIDENCE + "/" + UUID.randomUUID()), jwtOf(tenant.admin().getUser()),
                        "{\"title\":\"Audit logs\",\"type\":\"FILE\",\"collectedAt\":\"2026-12-01\",\"controlIds\":[]"
                                + versionField + "}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.version").value(ExceptionConstant.MSG_REQUIRED_VALUE));
    }

    /**
     * Purpose:
     * Checks that a risk create without assets, or with an empty list, is refused with 422 and stores no risk.
     *
     * Bigger picture:
     * A risk is a scenario on an asset; one without an asset has nothing to assess.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param assetField the asset field to send, empty for none
     * @throws Exception when a request cannot be performed or its body read
     */
    @ParameterizedTest
    @ValueSource(strings = {"", ",\"assetIds\":[]", ",\"assetIds\":null"})
    void createRisk_withoutAssets_answers422AndStoresNoRisk(String assetField) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, post(RISKS), jwtOf(tenant.admin().getUser()),
                        "{" + riskFields() + assetField + "}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.assetIds").exists());

        assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE organization_id = ?",
                tenant.organization().getId())).isZero();
    }

    /**
     * Purpose:
     * Checks that a risk create without a likelihood, or with a null one, is refused with 422 GEN_VAL_001
     * naming the likelihood, and that no risk is stored.
     *
     * Bigger picture:
     * The likelihood is half of the risk score, so a missing value must never be read as 0 and give the
     * risk a score that hides it from the treatment list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param ratingFields the rating fields to send, with the likelihood left out or null
     * @throws Exception when a request cannot be performed or its body read
     */
    @ParameterizedTest
    @ValueSource(strings = {"\"impact\":3", "\"likelihood\":null,\"impact\":3"})
    void createRisk_missingOrNullLikelihood_answers422NamingTheLikelihood(String ratingFields) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, post(RISKS), jwtOf(tenant.admin().getUser()),
                        "{" + riskFieldsWithRatings(ratingFields) + ",\"assetIds\":[\"" + UUID.randomUUID() + "\"]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.likelihood").value(ExceptionConstant.MSG_REQUIRED_VALUE));

        assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE organization_id = ?",
                tenant.organization().getId())).isZero();
    }

    /**
     * Purpose:
     * Checks that a risk create without an impact, or with a null one, is refused with 422 GEN_VAL_001
     * naming the impact, and that no risk is stored.
     *
     * Bigger picture:
     * The impact is the other half of the risk score, so a missing value must never be read as 0.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param ratingFields the rating fields to send, with the impact left out or null
     * @throws Exception when a request cannot be performed or its body read
     */
    @ParameterizedTest
    @ValueSource(strings = {"\"likelihood\":4", "\"likelihood\":4,\"impact\":null"})
    void createRisk_missingOrNullImpact_answers422NamingTheImpact(String ratingFields) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, post(RISKS), jwtOf(tenant.admin().getUser()),
                        "{" + riskFieldsWithRatings(ratingFields) + ",\"assetIds\":[\"" + UUID.randomUUID() + "\"]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.impact").value(ExceptionConstant.MSG_REQUIRED_VALUE));

        assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE organization_id = ?",
                tenant.organization().getId())).isZero();
    }

    /**
     * Purpose:
     * Checks that a risk edit without a likelihood, or with a null one, is refused with 422 GEN_VAL_001
     * naming the likelihood.
     *
     * Bigger picture:
     * An edit replaces the assessment the client owns, so a missing likelihood must be refused before any
     * service runs instead of being stored as 0.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param ratingFields the rating fields to send, with the likelihood left out or null
     * @throws Exception when a request cannot be performed or its body read
     */
    @ParameterizedTest
    @ValueSource(strings = {"\"impact\":3", "\"likelihood\":null,\"impact\":3"})
    void updateRisk_missingOrNullLikelihood_answers422NamingTheLikelihood(String ratingFields) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(RISKS + "/" + UUID.randomUUID()), jwtOf(tenant.admin().getUser()),
                        "{" + riskFieldsWithRatings(ratingFields) + riskLinkFields() + ",\"version\":0}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.likelihood").value(ExceptionConstant.MSG_REQUIRED_VALUE));
    }

    /**
     * Purpose:
     * Checks that a risk edit without an impact, or with a null one, is refused with 422 GEN_VAL_001 naming
     * the impact.
     *
     * Bigger picture:
     * An edit replaces the assessment the client owns, so a missing impact must be refused before any
     * service runs instead of being stored as 0.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param ratingFields the rating fields to send, with the impact left out or null
     * @throws Exception when a request cannot be performed or its body read
     */
    @ParameterizedTest
    @ValueSource(strings = {"\"likelihood\":4", "\"likelihood\":4,\"impact\":null"})
    void updateRisk_missingOrNullImpact_answers422NamingTheImpact(String ratingFields) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(RISKS + "/" + UUID.randomUUID()), jwtOf(tenant.admin().getUser()),
                        "{" + riskFieldsWithRatings(ratingFields) + riskLinkFields() + ",\"version\":0}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.impact").value(ExceptionConstant.MSG_REQUIRED_VALUE));
    }
}
