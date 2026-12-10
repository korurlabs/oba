package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.time.BusinessCalendar;

/**
 * Purpose:
 * Pins the risk review endpoint against the migrated database: an approving review approves the risk with its
 * reviewers, every review moves the review days and raises the version, the detail lists the reviews newest first,
 * the list carries the review days, sorts by the next review and filters overdue risks. A stale version answers 409
 * KAZ_STA_033, another organization's risk 404 KAZ_NOT_026, each invalid field 422, and a member 403. A risk may be
 * IN_REVIEW with or without its last approval.
 *
 * Bigger picture:
 * ISO/IEC 27001 asks for a dated owner approval of the risk treatment and for reassessment at planned intervals;
 * the review history is that record, so its rules are pinned end to end.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
class ComplianceRiskReviewIT extends AbstractComplianceRegisterIT {

    /**
     * Purpose:
     * Builds the review endpoint of a risk.
     *
     * Bigger picture:
     * Reviews are a sub-resource of the risk they review.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param riskId the risk
     * @return the endpoint path
     */
    private static String reviews(String riskId) {
        return RISKS + "/" + riskId + "/reviews";
    }

    /**
     * Purpose:
     * Returns today on the business calendar, the Istanbul day the server compares review days with.
     *
     * Bigger picture:
     * A review may not be dated after today on the business calendar, so the valid bodies are dated today.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @return today in Istanbul
     */
    private static LocalDate today() {
        return LocalDate.now(BusinessCalendar.ZONE);
    }

    /**
     * Purpose:
     * Builds the fields of a valid review as raw JSON values: today, APPROVED, a note, no reviewers, a next review in
     * twelve months and the given version.
     *
     * Bigger picture:
     * Each refusal case changes or drops one field of an otherwise valid review.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param version the risk version the review is based on
     * @return the fields by JSON name, in body order
     */
    private static Map<String, String> validReviewFields(long version) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("reviewedOn", "\"" + today() + "\"");
        fields.put("outcome", "\"APPROVED\"");
        fields.put("note", "\"Treatment plan reviewed with the owners.\"");
        fields.put("reviewerIds", "[]");
        fields.put("nextReviewOn", "\"" + today().plusMonths(12) + "\"");
        fields.put("version", String.valueOf(version));
        return fields;
    }

    /**
     * Purpose:
     * Writes review fields as a JSON body; a field with a null value is left out.
     *
     * Bigger picture:
     * A missing field and a wrong value are refused differently, so the cases can drop a field entirely.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param fields the raw JSON values by field name
     * @return the JSON body
     */
    private static String toJson(Map<String, String> fields) {
        List<String> members = new ArrayList<>();
        for (Map.Entry<String, String> field : fields.entrySet()) {
            // A null value means the field is not sent at all.
            if (field.getValue() != null) {
                members.add("\"" + field.getKey() + "\":" + field.getValue());
            }
        }
        return "{" + String.join(",", members) + "}";
    }

    /**
     * Purpose:
     * Builds a valid review body with the given outcome, reviewers, days and version.
     *
     * Bigger picture:
     * The success cases vary the outcome, the reviewers and the days.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param outcome the outcome
     * @param reviewerIds the reviewer IDs as a JSON array
     * @param reviewedOn the review day
     * @param nextReviewOn the next review day
     * @param version the risk version
     * @return the JSON body
     */
    private static String reviewBody(String outcome, String reviewerIds, LocalDate reviewedOn, LocalDate nextReviewOn,
                                     long version) {
        Map<String, String> fields = validReviewFields(version);
        fields.put("outcome", "\"" + outcome + "\"");
        fields.put("reviewerIds", reviewerIds);
        fields.put("reviewedOn", "\"" + reviewedOn + "\"");
        fields.put("nextReviewOn", "\"" + nextReviewOn + "\"");
        return toJson(fields);
    }

    /**
     * Purpose:
     * Reads the stored version of a risk.
     *
     * Bigger picture:
     * A review is based on the version the client read, so the cases send the stored one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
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
     * A refused review must leave no row behind.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param riskId the risk
     * @return the number of reviews
     */
    private long reviewCount(String riskId) {
        return count("SELECT count(*) FROM kazan.compliance_risk_reviews WHERE risk_id = ?::uuid", riskId);
    }

    /**
     * Purpose:
     * Pins the recording of a review and its effect on the risk.
     *
     * Bigger picture:
     * The review is the dated owner approval, so the risk must show it at once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     */
    @Nested
    @DisplayName("Recording a review")
    class RecordReview {

        /**
         * Purpose:
         * Pins that an APPROVED review by two members answers 201 with the approved risk, its review days, a raised
         * version and the review with both reviewers.
         *
         * Bigger picture:
         * The owners approve the treatment plan together, and the register shows who and when.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("An approving review by two members approves the risk, moves its review days and raises the "
                + "version once")
        void approvingReview_approvesTheRiskAndListsTheReview() throws Exception {
            // Arrange: a draft risk and two members of the organization as reviewers.
            Tenant tenant = newTenant();
            String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
            long version = riskVersion(risk);
            String owner = tenant.owner().getUser().getId().toString();
            String member = tenant.member().getUser().getId().toString();
            LocalDate nextReviewOn = today().plusMonths(12);

            // Act: the admin records an approving review by the owner and the member.
            ResultActions review = postAsAdmin(tenant, reviews(risk), reviewBody("APPROVED",
                    idArray(owner, member), today(), nextReviewOn, version));

            // Assert
            // The risk is approved today, its review days follow the review and the version is raised.
            review.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.approval").value("APPROVED"))
                    .andExpect(jsonPath("$.data.approvedOn").value(today().toString()))
                    .andExpect(jsonPath("$.data.lastReviewedOn").value(today().toString()))
                    .andExpect(jsonPath("$.data.nextReviewOn").value(nextReviewOn.toString()))
                    .andExpect(jsonPath("$.data.reviews.length()").value(1))
                    .andExpect(jsonPath("$.data.reviews[0].outcome").value("APPROVED"))
                    .andExpect(jsonPath("$.data.reviews[0].reviewedOn").value(today().toString()))
                    .andExpect(jsonPath("$.data.reviews[0].nextReviewOn").value(nextReviewOn.toString()))
                    .andExpect(jsonPath("$.data.reviews[0].note").value("Treatment plan reviewed with the owners."))
                    .andExpect(jsonPath("$.data.reviews[0].createdById")
                            .value(tenant.admin().getUser().getId().toString()))
                    .andExpect(jsonPath("$.data.reviews[0].reviewers.length()").value(2));
            // The approvers name both reviewers, and the review and its reviewers are stored.
            MvcResult result = review.andReturn();
            assertThat(read(result, "$.data.approvedBy")).contains(" and ");
            // The answer carries the version raised by exactly one, which is the one stored.
            long answeredVersion = Long.parseLong(read(result, "$.data.version"));
            assertThat(answeredVersion).isEqualTo(version + 1).isEqualTo(riskVersion(risk));
            assertThat(reviewCount(risk)).isEqualTo(1);
            assertThat(count("SELECT count(*) FROM kazan.compliance_risk_review_reviewers reviewer "
                    + "JOIN kazan.compliance_risk_reviews review ON review.id = reviewer.review_id "
                    + "WHERE review.risk_id = ?::uuid", risk)).isEqualTo(2);
        }

        /**
         * Purpose:
         * Pins that a NO_CHANGE review without reviewers is signed by the admin, keeps the draft, and that the detail
         * lists a later review first.
         *
         * Bigger picture:
         * A reassessment without approval must not make a draft look approved, and the newest review leads.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("A review that does not approve keeps the draft, is signed by the admin, and the newest review is listed first")
        void nonApprovingReviews_keepTheDraftAndListNewestFirst() throws Exception {
            // Arrange: a draft risk.
            Tenant tenant = newTenant();
            String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));

            // Act: the admin records a CHANGED review last month, then a NO_CHANGE review today.
            postAsAdmin(tenant, reviews(risk), reviewBody("CHANGED", "[]", today().minusMonths(1),
                    today().plusMonths(2), riskVersion(risk))).andExpect(status().isCreated());
            ResultActions second = postAsAdmin(tenant, reviews(risk), reviewBody("NO_CHANGE", "[]", today(),
                    today().plusMonths(6), riskVersion(risk)));

            // Assert: the draft stays, the admin signed, and today's review comes first.
            second.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.approval").value("DRAFT"))
                    .andExpect(jsonPath("$.data.approvedOn").doesNotExist())
                    .andExpect(jsonPath("$.data.lastReviewedOn").value(today().toString()))
                    .andExpect(jsonPath("$.data.reviews.length()").value(2))
                    .andExpect(jsonPath("$.data.reviews[0].outcome").value("NO_CHANGE"))
                    .andExpect(jsonPath("$.data.reviews[1].outcome").value("CHANGED"))
                    .andExpect(jsonPath("$.data.reviews[0].reviewers[0].id")
                            .value(tenant.admin().getUser().getId().toString()));
            // The detail read by a member shows the same history.
            mockMvc.perform(in(tenant, get(RISKS + "/" + risk), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.reviews.length()").value(2))
                    .andExpect(jsonPath("$.data.reviews[0].outcome").value("NO_CHANGE"));
        }

        /**
         * Purpose:
         * Pins that a review based on an older version answers 409 KAZ_STA_033 and stores nothing.
         *
         * Bigger picture:
         * A second review sent with the same version, or one after an edit, must reload first.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("A review based on a version the first review replaced is refused with 409 and stores nothing")
        void staleVersion_isRefusedWithConflict() throws Exception {
            // Arrange: a risk reviewed once at its first version.
            Tenant tenant = newTenant();
            String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
            long firstVersion = riskVersion(risk);
            postAsAdmin(tenant, reviews(risk), reviewBody("NO_CHANGE", "[]", today(), today().plusMonths(12),
                    firstVersion)).andExpect(status().isCreated());

            // Act: a second review is sent with the same, now outdated, version.
            ResultActions second = postAsAdmin(tenant, reviews(risk), toJson(validReviewFields(firstVersion)));

            // Assert: the review is refused as a conflict, only the first one is stored and the version stays at
            // the one the first review handed out.
            second.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAZ_STA_033"));
            assertThat(reviewCount(risk)).isEqualTo(1);
            assertThat(riskVersion(risk)).isEqualTo(firstVersion + 1);
        }

        /**
         * Purpose:
         * Pins that a review which repeats the last one, so it changes no risk field, still raises the version by
         * exactly one, and that the version it replaced is refused after it.
         *
         * Bigger picture:
         * Every review is a new record a client must see, so it always hands out a new version; a double raise would
         * make a client that adds one to its version think someone else changed the risk.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("A review that changes no risk field still raises the version by exactly one")
        void reviewWithoutFieldChanges_raisesTheVersionByOne() throws Exception {
            // Arrange: a risk reviewed today with NO_CHANGE and a next review in twelve months, by the same admin.
            Tenant tenant = newTenant();
            String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
            postAsAdmin(tenant, reviews(risk), reviewBody("NO_CHANGE", "[]", today(), today().plusMonths(12),
                    riskVersion(risk))).andExpect(status().isCreated());
            long versionAfterFirst = riskVersion(risk);

            // Act: the same admin records the same review again, which leaves every risk field as it was.
            MvcResult repeated = postAsAdmin(tenant, reviews(risk), reviewBody("NO_CHANGE", "[]", today(),
                    today().plusMonths(12), versionAfterFirst)).andExpect(status().isCreated()).andReturn();

            // Assert
            // The version moved by exactly one, in the answer and in the database.
            long answeredVersion = Long.parseLong(read(repeated, "$.data.version"));
            assertThat(answeredVersion).isEqualTo(versionAfterFirst + 1).isEqualTo(riskVersion(risk));
            assertThat(reviewCount(risk)).isEqualTo(2);
            // The version the repeated review replaced is refused after it.
            postAsAdmin(tenant, reviews(risk), reviewBody("NO_CHANGE", "[]", today(), today().plusMonths(12),
                    versionAfterFirst)).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAZ_STA_033"));
            assertThat(riskVersion(risk)).isEqualTo(answeredVersion);
        }

        /**
         * Purpose:
         * Pins that a review of another organization's risk answers 404 KAZ_NOT_026.
         *
         * Bigger picture:
         * A risk of another tenant reads as missing, never as forbidden.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("A review of another organization's risk, or of no risk, is refused with 404")
        void riskOfAnotherOrganization_readsAsMissing() throws Exception {
            // Arrange: a risk of another organization.
            Tenant other = newTenant();
            String foreignRisk = createRisk(other, "Leak", createAsset(other, "AKS"));
            Tenant tenant = newTenant();

            // Act and Assert: the admin's review of the foreign risk reads as missing.
            postAsAdmin(tenant, reviews(foreignRisk), toJson(validReviewFields(0)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAZ_NOT_026"));

            // Act and Assert: a review of an unknown risk reads as missing too.
            postAsAdmin(tenant, reviews(UUID.randomUUID().toString()), toJson(validReviewFields(0)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAZ_NOT_026"));
            assertThat(reviewCount(foreignRisk)).isZero();
        }

        /**
         * Purpose:
         * Pins that a member without the admin role is refused with 403.
         *
         * Bigger picture:
         * Reviews change the approval, so they are register writes for admins only.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("A member who is not an admin is refused with 403")
        void member_isForbidden() throws Exception {
            // Arrange: a risk of the organization.
            Tenant tenant = newTenant();
            String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));

            // Act: the member records a review.
            ResultActions review = mockMvc.perform(in(tenant, post(reviews(risk)), jwtOf(tenant.member().getUser()),
                    toJson(validReviewFields(riskVersion(risk)))));

            // Assert: the member is refused and nothing is stored.
            review.andExpect(status().isForbidden());
            assertThat(reviewCount(risk)).isZero();
        }
    }

    /**
     * Purpose:
     * Lists the request fields that bean validation refuses with GEN_VAL_001: the field and its raw JSON value, null
     * to leave the field out.
     *
     * Bigger picture:
     * Each field of the review has its own limit, so each is refused on its own.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @return the cases: a name, the field and its value
     */
    static List<Arguments> invalidFields() {
        List<String> elevenIds = new ArrayList<>();
        for (int index = 0; index < 11; index++) {
            elevenIds.add(UUID.randomUUID().toString());
        }
        List<Arguments> cases = new ArrayList<>();
        cases.add(Arguments.of("no reviewedOn", "reviewedOn", null));
        cases.add(Arguments.of("no outcome", "outcome", null));
        cases.add(Arguments.of("no note", "note", null));
        cases.add(Arguments.of("a blank note", "note", "\"   \""));
        cases.add(Arguments.of("a note of 2001 characters", "note", "\"" + "n".repeat(2001) + "\""));
        cases.add(Arguments.of("eleven reviewers", "reviewerIds", idArray(elevenIds.toArray(new String[0]))));
        cases.add(Arguments.of("a null reviewer", "reviewerIds", "[null]"));
        cases.add(Arguments.of("no nextReviewOn", "nextReviewOn", null));
        cases.add(Arguments.of("no version", "version", null));
        return cases;
    }

    /**
     * Purpose:
     * Pins the refusals of each review field, with the code the API documents for it.
     *
     * Bigger picture:
     * Clients map the code to the message they show next to the field.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     */
    @Nested
    @DisplayName("Refusing an invalid review")
    class RefuseInvalidReview {

        /**
         * Purpose:
         * Pins that a missing or out-of-limit field answers 422 GEN_VAL_001 and stores nothing.
         *
         * Bigger picture:
         * Bean validation refuses the shape of the body before any rule runs.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @param name the case name
         * @param field the changed field
         * @param value the raw JSON value, null to leave the field out
         * @throws Exception if the request cannot be performed
         */
        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.apps.kazan.compliance.controller.integration.ComplianceRiskReviewIT#invalidFields")
        @DisplayName("A missing or out-of-limit field is refused with 422 GEN_VAL_001")
        void invalidField_isRefused(String name, String field, String value) throws Exception {
            // Arrange: a risk and a valid review with one field changed.
            Tenant tenant = newTenant();
            String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
            Map<String, String> fields = validReviewFields(riskVersion(risk));
            fields.put(field, value);

            // Act: the admin records the review.
            ResultActions review = postAsAdmin(tenant, reviews(risk), toJson(fields));

            // Assert: the review is refused as invalid and nothing is stored.
            review.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            assertThat(reviewCount(risk)).isZero();
        }

        /**
         * Purpose:
         * Pins that a review dated tomorrow on the business calendar answers 422 KAZ_VAL_097 naming the field.
         *
         * Bigger picture:
         * A review records a meeting that took place.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("A review dated tomorrow is refused with 422 KAZ_VAL_097")
        void reviewTomorrow_isRefused() throws Exception {
            // Arrange: a risk.
            Tenant tenant = newTenant();
            String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
            LocalDate tomorrow = today().plusDays(1);

            // Act and Assert: a review dated tomorrow is refused naming the review day.
            postAsAdmin(tenant, reviews(risk), reviewBody("APPROVED", "[]", tomorrow, tomorrow.plusMonths(1),
                    riskVersion(risk)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_097"))
                    .andExpect(jsonPath("$.error.errorValues.reviewedOn").value(tomorrow.toString()));
            assertThat(reviewCount(risk)).isZero();
        }

        /**
         * Purpose:
         * Pins that a next review on the review day, or past 24 months, answers 422 KAZ_VAL_098.
         *
         * Bigger picture:
         * Reassessment is planned after the review and within two years.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("A next review on the review day, or one day past 24 months, is refused with 422 KAZ_VAL_098")
        void nextReviewOutOfRange_isRefused() throws Exception {
            // Arrange: a risk.
            Tenant tenant = newTenant();
            String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));

            // Act and Assert: a next review on the review day is refused naming the next review.
            postAsAdmin(tenant, reviews(risk), reviewBody("APPROVED", "[]", today(), today(), riskVersion(risk)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_098"))
                    .andExpect(jsonPath("$.error.errorValues.nextReviewOn").value(today().toString()));

            // Act and Assert: a next review one day past 24 months is refused.
            postAsAdmin(tenant, reviews(risk), reviewBody("APPROVED", "[]", today(),
                    today().plusMonths(24).plusDays(1), riskVersion(risk)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_098"));
            assertThat(reviewCount(risk)).isZero();
        }

        /**
         * Purpose:
         * Pins that a reviewer of another organization answers 422 KAZ_VAL_099 naming the reviewer.
         *
         * Bigger picture:
         * Only members of the organization review its risks, and the answer reveals nothing of the other tenant.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("A reviewer of another organization is refused with 422 KAZ_VAL_099 naming the reviewer")
        void reviewerOfAnotherOrganization_isRefused() throws Exception {
            // Arrange: a risk and an admin of another organization.
            Tenant tenant = newTenant();
            String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
            String outsider = newTenant().admin().getUser().getId().toString();

            // Act and Assert: the review naming the outsider is refused naming the outsider.
            postAsAdmin(tenant, reviews(risk), reviewBody("APPROVED",
                    idArray(tenant.owner().getUser().getId().toString(), outsider), today(), today().plusMonths(12),
                    riskVersion(risk)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_099"))
                    .andExpect(jsonPath("$.error.errorValues.reviewerIds.length()").value(1))
                    .andExpect(jsonPath("$.error.errorValues.reviewerIds[0]").value(outsider));
            assertThat(reviewCount(risk)).isZero();
        }

        /**
         * Purpose:
         * Pins that an approval or an acceptance without the risk owner answers 422 KAZ_VAL_101 naming the effective
         * reviewers, while a reassessment without the owner is stored.
         *
         * Bigger picture:
         * ISO/IEC 27001 6.1.3 f: the risk owner approves the treatment plan and accepts the residual risk.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @param outcome the approving outcome
         * @throws Exception if the request cannot be performed
         */
        @ParameterizedTest
        @ValueSource(strings = {"APPROVED", "RESIDUAL_ACCEPTED"})
        @DisplayName("An approval or acceptance without the risk owner is refused with 422 KAZ_VAL_101 naming the reviewers")
        void approvalWithoutTheOwner_isRefused(String outcome) throws Exception {
            // Arrange: a risk owned by the tenant's OWNER, reviewed by the admin alone.
            Tenant tenant = newTenant();
            String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
            String admin = tenant.admin().getUser().getId().toString();

            // Act and Assert: the admin's approving review without reviewers is refused naming the admin.
            postAsAdmin(tenant, reviews(risk), reviewBody(outcome, "[]", today(), today().plusMonths(12),
                    riskVersion(risk)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_101"))
                    .andExpect(jsonPath("$.error.errorValues.reviewerIds.length()").value(1))
                    .andExpect(jsonPath("$.error.errorValues.reviewerIds[0]").value(admin));
            assertThat(reviewCount(risk)).isZero();

            // Act and Assert: a reassessment by the admin alone is stored.
            postAsAdmin(tenant, reviews(risk), reviewBody("NO_CHANGE", "[]", today(), today().plusMonths(12),
                    riskVersion(risk))).andExpect(status().isCreated());
        }

        /**
         * Purpose:
         * Pins that an approval or an acceptance with an internal auditor among its reviewers answers 422 KAZ_VAL_103
         * naming the auditor, while a reassessment with the auditor is stored.
         *
         * Bigger picture:
         * ISO/IEC 27001 9.2: internal auditors are objective and impartial, so they approve no treatment they audit.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @param outcome the approving outcome
         * @throws Exception if the request cannot be performed
         */
        @ParameterizedTest
        @ValueSource(strings = {"APPROVED", "RESIDUAL_ACCEPTED"})
        @DisplayName("An approval or acceptance with an internal auditor is refused with 422 KAZ_VAL_103 naming the auditor")
        void approvalWithAnInternalAuditor_isRefused(String outcome) throws Exception {
            // Arrange: a risk owned by the tenant's OWNER; the admin is the internal auditor.
            Tenant tenant = newTenant();
            String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
            String owner = tenant.owner().getUser().getId().toString();
            String admin = tenant.admin().getUser().getId().toString();
            jdbcTemplate.update("INSERT INTO shrine.organization_member_positions (member_id, position) "
                    + "VALUES (?, 'INTERNAL_AUDITOR'::shrine_organization_member_position_enum)", tenant.admin().getId());

            // Act and Assert: the approving review with the owner and the auditor is refused naming the auditor.
            postAsAdmin(tenant, reviews(risk), reviewBody(outcome, idArray(owner, admin), today(),
                    today().plusMonths(12), riskVersion(risk)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_103"))
                    .andExpect(jsonPath("$.error.errorValues.reviewerIds.length()").value(1))
                    .andExpect(jsonPath("$.error.errorValues.reviewerIds[0]").value(admin));
            assertThat(reviewCount(risk)).isZero();

            // Act and Assert: a reassessment with the same reviewers is stored.
            postAsAdmin(tenant, reviews(risk), reviewBody("NO_CHANGE", idArray(owner, admin), today(),
                    today().plusMonths(12), riskVersion(risk))).andExpect(status().isCreated());
        }
    }

    /**
     * Purpose:
     * Pins the review days in the risk list: the fields, the overdue filter and the sort.
     *
     * Bigger picture:
     * Risk owners plan their meetings from the risks due for review.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     */
    @Nested
    @DisplayName("Listing risks by their review")
    class ListByReview {

        /**
         * Purpose:
         * Reads the titles of the risks a list request answers, in order.
         *
         * Bigger picture:
         * The filter and sort cases compare titles.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @param tenant the organization and its members
         * @param query the query string
         * @return the titles in list order
         * @throws Exception if the request cannot be performed
         */
        private List<String> titles(Tenant tenant, String query) throws Exception {
            MvcResult result = mockMvc.perform(in(tenant, get(RISKS + query), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk()).andReturn();
            List<String> titles = JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].title");
            return titles;
        }

        /**
         * Purpose:
         * Pins that reviewOverdue=true keeps the never-reviewed and the overdue risks, false keeps the planned one,
         * no filter keeps all, the list and the detail carry the review days and the reviewOverdue flag, and
         * sortBy=nextReviewOn sorts by the next review.
         *
         * Bigger picture:
         * A risk never reviewed is as overdue as one whose planned review passed.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("The overdue filter keeps never-reviewed and overdue risks, and the list sorts by the next review")
        void overdueFilterAndSort_followTheNextReview() throws Exception {
            // Arrange: a risk never reviewed, one planned for next year, and one whose next review was last month.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");
            createRisk(tenant, "Never", asset);
            String planned = createRisk(tenant, "Planned", asset);
            String overdue = createRisk(tenant, "Overdue", asset);
            postAsAdmin(tenant, reviews(planned), reviewBody("NO_CHANGE", "[]", today(), today().plusMonths(12),
                    riskVersion(planned))).andExpect(status().isCreated());
            postAsAdmin(tenant, reviews(overdue), reviewBody("NO_CHANGE", "[]", today().minusMonths(3),
                    today().minusMonths(1), riskVersion(overdue))).andExpect(status().isCreated());

            // Act: the member lists the overdue, the planned, all risks, and all by next review.
            List<String> overdueTitles = titles(tenant, "?reviewOverdue=true");
            List<String> plannedTitles = titles(tenant, "?reviewOverdue=false");
            List<String> allTitles = titles(tenant, "");
            List<String> byNextReview = titles(tenant, "?sortBy=nextReviewOn");

            // Assert
            // The filter splits the risks by their next review.
            assertThat(overdueTitles).containsExactlyInAnyOrder("Never", "Overdue");
            assertThat(plannedTitles).containsExactly("Planned");
            assertThat(allTitles).hasSize(3);
            // The overdue risk sorts before the planned one.
            assertThat(byNextReview.indexOf("Overdue")).isLessThan(byNextReview.indexOf("Planned"));
            // The list carries the review days and the overdue flag of the filter's rule.
            mockMvc.perform(in(tenant, get(RISKS + "?reviewOverdue=false"), jwtOf(tenant.member().getUser()), null))
                    .andExpect(jsonPath("$.data[0].lastReviewedOn").value(today().toString()))
                    .andExpect(jsonPath("$.data[0].nextReviewOn").value(today().plusMonths(12).toString()))
                    .andExpect(jsonPath("$.data[0].reviewOverdue").value(false));
            MvcResult overdueRows = mockMvc.perform(in(tenant, get(RISKS + "?reviewOverdue=true"),
                    jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();
            List<Boolean> overdueFlags = JsonPath.read(overdueRows.getResponse().getContentAsString(),
                    "$.data[*].reviewOverdue");
            assertThat(overdueFlags).containsExactly(true, true);
            // The detail of the overdue risk says so too.
            mockMvc.perform(in(tenant, get(RISKS + "/" + overdue), jwtOf(tenant.member().getUser()), null))
                    .andExpect(jsonPath("$.data.reviewOverdue").value(true));
        }
    }

    /**
     * Purpose:
     * Pins the IN_REVIEW approval state on create.
     *
     * Bigger picture:
     * A risk under reassessment keeps its last approval or has none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     */
    @Nested
    @DisplayName("Creating a risk in review")
    class CreateInReview {

        /**
         * Purpose:
         * Pins that IN_REVIEW is accepted with both approval values or neither, and refused with one.
         *
         * Bigger picture:
         * Half an approval is no traceable approval.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("A risk in review is created with both approval values or neither, and refused with only one")
        void inReview_takesBothOrNeither() throws Exception {
            // Arrange: an asset.
            Tenant tenant = newTenant();
            String asset = createAsset(tenant, "AKS");
            String inReview = riskBody(tenant, "Leak", asset).replace("\"DRAFT\"", "\"IN_REVIEW\"");
            String withApproval = inReview.replace("\"IN_REVIEW\"",
                    "\"IN_REVIEW\",\"approvedOn\":\"" + today() + "\",\"approvedBy\":\"CISO\"");
            String withDateOnly = inReview.replace("\"IN_REVIEW\"",
                    "\"IN_REVIEW\",\"approvedOn\":\"" + today() + "\"");

            // Act and Assert: neither and both are accepted.
            postAsAdmin(tenant, RISKS, inReview).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.approval").value("IN_REVIEW"));
            postAsAdmin(tenant, RISKS, withApproval).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.approvedBy").value("CISO"));

            // Act and Assert: a date without approvers is refused.
            postAsAdmin(tenant, RISKS, withDateOnly).andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_069"));
        }
    }
}
