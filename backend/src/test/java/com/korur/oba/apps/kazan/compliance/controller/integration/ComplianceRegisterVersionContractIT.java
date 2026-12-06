package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Pins the request contract of the asset and risk writes: every edit names the version it read, a risk is
 * created with at least one asset, a risk create and edit both need a likelihood and an impact, and a risk edit
 * carries no links.
 *
 * Bigger picture:
 * The version keeps two admins from overwriting each other's edit of the same asset or risk unseen, so a body
 * without it must be refused before any service runs, with 422 GEN_VAL_001 and the field name, as
 * {@link com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler} answers a missing primitive.
 * A risk is a scenario on an asset, so its create needs one. The edit of a risk no longer replaces its assets:
 * PUT /risks/{id}/assets is the only way to change them, and an edit body that still sends assetIds is read
 * without them rather than refused, since Oba's Jackson setup ignores unknown properties. These checks run
 * before the service, so they hold whatever the service answers.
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
                        "{" + riskFields() + versionField + "}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.version").value(ExceptionConstant.MSG_REQUIRED_VALUE));
    }

    /**
     * Purpose:
     * Checks that each link replacement of a risk without a version is refused with 422 naming the field.
     *
     * Bigger picture:
     * The risk owns its join rows, so a link change is a write of the risk and is checked like an edit.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception when a request cannot be performed or its body read
     */
    @Test
    void riskLinkReplacements_withoutVersion_answer422NamingTheVersion() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        String risk = RISKS + "/" + UUID.randomUUID();

        mockMvc.perform(in(tenant, put(risk + "/assets"), jwtOf(admin),
                        "{\"assetIds\":[\"" + UUID.randomUUID() + "\"]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.version").value(ExceptionConstant.MSG_REQUIRED_VALUE));
        mockMvc.perform(in(tenant, put(risk + "/requirements"), jwtOf(admin),
                        "{\"frameworkKey\":\"ISO27001:2022\",\"requirementIds\":[]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.version").value(ExceptionConstant.MSG_REQUIRED_VALUE));
        mockMvc.perform(in(tenant, put(risk + "/vulnerabilities"), jwtOf(admin), "{\"vulnerabilityIds\":[]}"))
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
     * Checks that a risk edit body that still sends assetIds passes the body checks, so the field is read past.
     *
     * Bigger picture:
     * The edit carries no links any more; Oba ignores unknown properties, so an older client that still sends
     * assetIds is neither refused nor able to change the assets through the edit. The answer here comes from
     * the service for an unknown risk, never from the body checks (400 or 422).
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception when a request cannot be performed or its body read
     */
    @Test
    void updateRisk_bodyWithAssetIds_isReadWithoutThem() throws Exception {
        Tenant tenant = newTenant();

        int answer = mockMvc.perform(in(tenant, put(RISKS + "/" + UUID.randomUUID()), jwtOf(tenant.admin().getUser()),
                        "{" + riskFields() + ",\"assetIds\":[\"" + UUID.randomUUID() + "\"],\"version\":0}"))
                .andReturn().getResponse().getStatus();

        assertThat(answer).isNotIn(400, 422);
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
                        "{" + riskFieldsWithRatings(ratingFields) + ",\"version\":0}"))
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
                        "{" + riskFieldsWithRatings(ratingFields) + ",\"version\":0}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.impact").value(ExceptionConstant.MSG_REQUIRED_VALUE));
    }
}
