package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Purpose:
 * Pins the policy endpoints against the migrated database: a member reads and an admin writes, a create takes the
 * next KPOL key and the review dates from today, an edit recomputes the next review from the interval, "mark
 * reviewed" moves both dates, a delete hides the policy but never frees its number, the review-due filter compares
 * with today, and the table checks refuse rows the application would never write.
 *
 * Bigger picture:
 * The policy register is what an organization shows an ISO/IEC 27001 auditor as its written policies (A.5.1), so
 * a key handed out stays that policy's key, the review dates cannot contradict each other and a member can read
 * but never change the register.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
class CompliancePolicyControllerIT extends AbstractComplianceRegisterIT {

    // Endpoint of the policy register.
    private static final String POLICIES = "/kazan/compliance/policies";

    /**
     * Purpose:
     * Builds the JSON body of a policy create request with the owner CISO and a short Markdown body.
     *
     * Bigger picture:
     * Every test needs a valid policy; only the title, the interval and the controls differ.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param title the title, sent as given
     * @param intervalMonths the review interval in months
     * @param controlIds the JSON array of control IDs
     * @return the JSON body
     */
    private static String policyBody(String title, int intervalMonths, String controlIds) {
        return ("{\"title\":\"%s\",\"ownerRole\":\"CISO\",\"reviewIntervalMonths\":%d,"
                + "\"body\":\"## Purpose\\n\\nProtect information.\",\"controlIds\":%s}")
                .formatted(title, intervalMonths, controlIds);
    }

    /**
     * Purpose:
     * Builds the JSON body of a policy update request.
     *
     * Bigger picture:
     * An update is the full new state plus the version the client read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param title the new title
     * @param intervalMonths the new review interval in months
     * @param body the new Markdown body
     * @param controlIds the JSON array of control IDs
     * @param version the version the client read
     * @return the JSON body
     */
    private static String policyUpdateBody(String title, int intervalMonths, String body, String controlIds,
            long version) {
        return ("{\"title\":\"%s\",\"ownerRole\":\"CISO\",\"reviewIntervalMonths\":%d,\"body\":\"%s\","
                + "\"controlIds\":%s,\"version\":%d}").formatted(title, intervalMonths, body, controlIds, version);
    }

    /**
     * Purpose:
     * Creates a policy of 12 months through the API as the admin and returns its ID.
     *
     * Bigger picture:
     * Most tests start from one existing policy.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param tenant the organization and its members
     * @param title the title
     * @return the policy ID
     * @throws Exception if the request cannot be performed
     */
    private String createPolicy(Tenant tenant, String title) throws Exception {
        return createdId(postAsAdmin(tenant, POLICIES, policyBody(title, 12, "[]")));
    }

    /**
     * Purpose:
     * Lists the policy keys the member sees for a query string, in the order the API answers them.
     *
     * Bigger picture:
     * The filter tests compare lists of keys, not whole bodies.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param tenant the organization and its members
     * @param query the query string with its leading question mark, or an empty string
     * @return the keys in list order
     * @throws Exception if the request cannot be performed
     */
    private List<String> listedKeys(Tenant tenant, String query) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get(POLICIES + query), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andReturn();
        int size = Integer.parseInt(read(result, "$.data.length()"));
        List<String> keys = new ArrayList<>();
        for (int index = 0; index < size; index++) {
            keys.add(read(result, "$.data[" + index + "].key"));
        }
        return keys;
    }

    /**
     * Purpose:
     * Inserts a policy row directly, so the table checks are reached without the application's own validation.
     *
     * Bigger picture:
     * The database is the last guard of the register; these rows are what a bug in the application could write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param tenant the organization
     * @param number the policy number
     * @param key the policy key
     * @param title the title
     * @param ownerRole the owner role
     * @param body the body
     * @param intervalMonths the review interval
     * @param lastReviewedOn the last review day
     * @param nextReviewOn the next review day
     */
    private void insertPolicyRow(Tenant tenant, int number, String key, String title, String ownerRole, String body,
            int intervalMonths, LocalDate lastReviewedOn, LocalDate nextReviewOn) {
        jdbcTemplate.update("INSERT INTO kazan.compliance_policies (organization_id, number, key, title, owner_role, "
                        + "body, review_interval_months, last_reviewed_on, next_review_on) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                tenant.organization().getId(), number, key, title, ownerRole, body, intervalMonths,
                java.sql.Date.valueOf(lastReviewedOn), java.sql.Date.valueOf(nextReviewOn));
    }

    /**
     * Purpose:
     * Moves the review dates of a stored policy, as the passing of time would.
     *
     * Bigger picture:
     * The review-due filter compares with today, so the tests age a policy instead of waiting.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param policyId the policy ID
     * @param lastReviewedOn the last review day
     * @param nextReviewOn the next review day
     */
    private void setReviewDates(String policyId, LocalDate lastReviewedOn, LocalDate nextReviewOn) {
        jdbcTemplate.update("UPDATE kazan.compliance_policies SET last_reviewed_on = ?, next_review_on = ? "
                        + "WHERE id = ?::uuid", java.sql.Date.valueOf(lastReviewedOn),
                java.sql.Date.valueOf(nextReviewOn), policyId);
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    // -------------------------------------------------------------------------
    // Tests
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Roles")
    class Roles {

        @Test
        @DisplayName("A member reads the list and one policy, because every member may see the ISMS records")
        void member_readsListAndDetail() throws Exception {
            // Arrange: a new organization with one policy.
            Tenant tenant = newTenant();
            String policy = createPolicy(tenant, "Access control");

            // Act: the member lists the policies and reads one.
            ResultActions list = mockMvc.perform(in(tenant, get(POLICIES), jwtOf(tenant.member().getUser()), null));
            ResultActions detail = mockMvc.perform(in(tenant, get(POLICIES + "/" + policy),
                    jwtOf(tenant.member().getUser()), null));

            // Assert: both answer 200 with the policy.
            list.andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].key").value("KPOL-01"));
            detail.andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(policy))
                    .andExpect(jsonPath("$.data.body").value("## Purpose\n\nProtect information."));
        }

        @Test
        @DisplayName("A member who creates, edits, reviews or deletes a policy is refused with 403 ORG_SEC_003 and the policy stays unchanged")
        void memberWrites_areForbidden() throws Exception {
            // Arrange: a new organization with one policy.
            Tenant tenant = newTenant();
            String policy = createPolicy(tenant, "Access control");

            // Act: the member tries all four writes.
            ResultActions create = mockMvc.perform(in(tenant, post(POLICIES), jwtOf(tenant.member().getUser()),
                    policyBody("Second", 12, "[]")));
            ResultActions update = mockMvc.perform(in(tenant, put(POLICIES + "/" + policy),
                    jwtOf(tenant.member().getUser()), policyUpdateBody("Changed", 12, "text", "[]", 0)));
            ResultActions review = mockMvc.perform(in(tenant, post(POLICIES + "/" + policy + "/review"),
                    jwtOf(tenant.member().getUser()), "{\"version\":0}"));
            ResultActions removal = mockMvc.perform(in(tenant, delete(POLICIES + "/" + policy),
                    jwtOf(tenant.member().getUser()), null));

            // Assert: every write answers 403 and the register still holds the one unchanged, undeleted policy.
            create.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
            update.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
            review.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
            removal.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE organization_id = ?",
                    tenant.organization().getId())).isEqualTo(1);
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE id = ?::uuid "
                    + "AND title = 'Access control' AND version = 0 AND NOT deleted", policy)).isEqualTo(1);
        }

        @Test
        @DisplayName("An admin creates, edits, reviews and deletes a policy, and each write answers 2xx")
        void admin_writesAllFour() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin creates, edits, reviews and deletes in turn.
            String policy = createPolicy(tenant, "Access control");
            ResultActions update = putAsAdmin(tenant, POLICIES + "/" + policy,
                    policyUpdateBody("Access control v2", 12, "new", "[]", 0));
            long versionAfterUpdate = versionIn(update);
            ResultActions review = postAsAdmin(tenant, POLICIES + "/" + policy + "/review",
                    "{\"version\":" + versionAfterUpdate + "}");
            long versionAfterReview = versionIn(review);
            ResultActions removal = mockMvc.perform(in(tenant, delete(POLICIES + "/" + policy),
                    jwtOf(tenant.admin().getUser()), null));

            // Assert: the versions rose with each write and the delete answered 200.
            assertThat(versionAfterUpdate).isGreaterThan(0);
            assertThat(versionAfterReview).isGreaterThan(versionAfterUpdate);
            removal.andExpect(status().isOk());
        }
    }

    @Nested
    @DisplayName("Creating a policy")
    class CreatePolicy {

        @Test
        @DisplayName("A valid policy takes KPOL-01, a stripped title, today as last review and today plus the interval as next review")
        void validPolicy_takesTheFirstKeyAndTheReviewDates() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin creates a policy of 6 months with a padded title.
            ResultActions creation = postAsAdmin(tenant, POLICIES, policyBody("  Access control  ", 6, "[]"));

            // Assert: the answer carries the key, title and the two dates, and the row is stored with them.
            creation.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.key").value("KPOL-01"))
                    .andExpect(jsonPath("$.data.number").value(1))
                    .andExpect(jsonPath("$.data.title").value("Access control"))
                    .andExpect(jsonPath("$.data.lastReviewedOn").value(today().toString()))
                    .andExpect(jsonPath("$.data.nextReviewOn").value(today().plusMonths(6).toString()))
                    .andExpect(jsonPath("$.data.version").value(0));
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE organization_id = ? "
                    + "AND key = 'KPOL-01' AND next_review_on = last_reviewed_on + interval '6 months'",
                    tenant.organization().getId())).isEqualTo(1);
        }

        @Test
        @DisplayName("A policy links the controls of its organization, and a control of another organization is refused with 422 KAZ_VAL_076")
        void controls_ofAnotherOrganization_areRefused() throws Exception {
            // Arrange: two organizations, each with a control.
            Tenant tenant = newTenant();
            Tenant other = newTenant();
            String ownControl = createControl(tenant, "Own");
            String foreignControl = createControl(other, "Foreign");

            // Act: the admin links the own control, then the foreign one.
            ResultActions linked = postAsAdmin(tenant, POLICIES, policyBody("Linked", 12, idArray(ownControl)));
            ResultActions foreign = postAsAdmin(tenant, POLICIES, policyBody("Foreign", 12, idArray(foreignControl)));

            // Assert: the own control is linked and the foreign one is refused without using a number.
            linked.andExpect(status().isCreated()).andExpect(jsonPath("$.data.controlIds[0]").value(ownControl));
            foreign.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_076"));
            assertThat(count("SELECT policy_key_counter FROM kazan.compliance_settings WHERE organization_id = ?",
                    tenant.organization().getId())).isEqualTo(1);
        }

        @Test
        @DisplayName("An interval of 0 or 37 months, a blank title and a missing control list are refused with 422 GEN_VAL_001")
        void invalidRequest_isRefused() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin posts the invalid requests.
            ResultActions zero = postAsAdmin(tenant, POLICIES, policyBody("Access", 0, "[]"));
            ResultActions tooLong = postAsAdmin(tenant, POLICIES, policyBody("Access", 37, "[]"));
            ResultActions blank = postAsAdmin(tenant, POLICIES, policyBody("   ", 12, "[]"));
            ResultActions noControls = postAsAdmin(tenant, POLICIES,
                    "{\"title\":\"x\",\"ownerRole\":\"CISO\",\"reviewIntervalMonths\":12,\"body\":\"b\"}");

            // Assert: all four answer 422 and nothing is stored.
            zero.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            tooLong.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            blank.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            noControls.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE organization_id = ?",
                    tenant.organization().getId())).isZero();
        }
    }

    @Nested
    @DisplayName("Claiming a KPOL key")
    class KeyClaiming {

        @Test
        @DisplayName("Policies take KPOL-01, KPOL-02 and KPOL-03 in order, and a changed prefix applies to the next one only")
        void keys_followTheCounterAndThePrefixInForce() throws Exception {
            // Arrange: a new organization with two policies.
            Tenant tenant = newTenant();
            createPolicy(tenant, "One");
            ResultActions second = postAsAdmin(tenant, POLICIES, policyBody("Two", 12, "[]"));
            putAsAdmin(tenant, SETTINGS, "{\"controlKeyPrefix\":\"KCTL\",\"policyKeyPrefix\":\"POLX\"}")
                    .andExpect(status().isOk());

            // Act: the admin creates a third policy.
            ResultActions third = postAsAdmin(tenant, POLICIES, policyBody("Three", 12, "[]"));

            // Assert: the second kept KPOL-02, the third takes POLX-03 and the counter stands at 3.
            second.andExpect(jsonPath("$.data.key").value("KPOL-02"));
            third.andExpect(jsonPath("$.data.key").value("POLX-03"));
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE organization_id = ? "
                    + "AND key = 'KPOL-01'", tenant.organization().getId())).isEqualTo(1);
            assertThat(count("SELECT policy_key_counter FROM kazan.compliance_settings WHERE organization_id = ?",
                    tenant.organization().getId())).isEqualTo(3);
        }

        @Test
        @DisplayName("Two organizations each start at KPOL-01, because the counter belongs to the organization")
        void counters_areSeparatePerOrganization() throws Exception {
            // Arrange: two new organizations.
            Tenant first = newTenant();
            Tenant second = newTenant();

            // Act: each admin creates a policy.
            ResultActions firstPolicy = postAsAdmin(first, POLICIES, policyBody("A", 12, "[]"));
            ResultActions secondPolicy = postAsAdmin(second, POLICIES, policyBody("B", 12, "[]"));

            // Assert: both answer KPOL-01.
            firstPolicy.andExpect(jsonPath("$.data.key").value("KPOL-01"));
            secondPolicy.andExpect(jsonPath("$.data.key").value("KPOL-01"));
        }

        @Test
        @DisplayName("A deleted policy keeps its row and its number, so the next policy takes KPOL-02, never KPOL-01 again")
        void deletedPolicy_neverFreesItsNumber() throws Exception {
            // Arrange: a policy that the admin deletes.
            Tenant tenant = newTenant();
            String policy = createPolicy(tenant, "One");
            mockMvc.perform(in(tenant, delete(POLICIES + "/" + policy), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk());

            // Act: the admin creates another policy and the member reads the deleted one.
            ResultActions next = postAsAdmin(tenant, POLICIES, policyBody("Two", 12, "[]"));
            ResultActions deleted = mockMvc.perform(in(tenant, get(POLICIES + "/" + policy),
                    jwtOf(tenant.member().getUser()), null));

            // Assert: the new key is KPOL-02, the deleted policy is not found and its row is flagged, not removed.
            next.andExpect(jsonPath("$.data.key").value("KPOL-02"));
            deleted.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("KAZ_NOT_030"));
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE id = ?::uuid AND deleted",
                    policy)).isEqualTo(1);
            assertThat(listedKeys(tenant, "")).containsExactly("KPOL-02");
        }
    }

    @Nested
    @DisplayName("Editing a policy")
    class UpdatePolicy {

        @Test
        @DisplayName("An edit overwrites the text and links the controls, and a new interval moves the next review from the last review")
        void edit_overwritesAndRecomputesTheNextReview() throws Exception {
            // Arrange
            // A policy of 12 months whose last review was a year ago, and one control.
            Tenant tenant = newTenant();
            String policy = createPolicy(tenant, "Access control");
            setReviewDates(policy, LocalDate.of(2025, 12, 1), LocalDate.of(2026, 12, 1));
            String control = createControl(tenant, "Access");

            // Act: the admin changes the interval to 6 months, the body, and links the control.
            ResultActions edit = putAsAdmin(tenant, POLICIES + "/" + policy,
                    policyUpdateBody("Access policy", 6, "Rewritten", idArray(control), 0));

            // Assert: the key stays, the text and links change, the last review stays and the next review is 6 months later.
            edit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.key").value("KPOL-01"))
                    .andExpect(jsonPath("$.data.title").value("Access policy"))
                    .andExpect(jsonPath("$.data.body").value("Rewritten"))
                    .andExpect(jsonPath("$.data.controlIds[0]").value(control))
                    .andExpect(jsonPath("$.data.lastReviewedOn").value("2025-12-01"))
                    .andExpect(jsonPath("$.data.nextReviewOn").value("2026-06-01"))
                    .andExpect(jsonPath("$.data.version").value(1));
        }

        @Test
        @DisplayName("An edit with an empty control list removes the links")
        void emptyControlList_removesTheLinks() throws Exception {
            // Arrange: a policy linked to one control.
            Tenant tenant = newTenant();
            String control = createControl(tenant, "Access");
            String policy = createdId(postAsAdmin(tenant, POLICIES, policyBody("Linked", 12, idArray(control))));

            // Act: the admin saves it with no controls.
            ResultActions edit = putAsAdmin(tenant, POLICIES + "/" + policy,
                    policyUpdateBody("Linked", 12, "text", "[]", 0));

            // Assert: the answer and the join table hold no link.
            edit.andExpect(status().isOk()).andExpect(jsonPath("$.data.controlIds.length()").value(0));
            assertThat(count("SELECT count(*) FROM kazan.compliance_policy_controls WHERE policy_id = ?::uuid",
                    policy)).isZero();
        }

        @Test
        @DisplayName("An edit with an old version is refused with 409 KAZ_STA_035 and the stored policy stays unchanged")
        void staleVersion_isRefused() throws Exception {
            // Arrange: a policy edited once, so version 0 is old.
            Tenant tenant = newTenant();
            String policy = createPolicy(tenant, "Access control");
            putAsAdmin(tenant, POLICIES + "/" + policy, policyUpdateBody("First", 12, "a", "[]", 0))
                    .andExpect(status().isOk());

            // Act: a second client saves with version 0.
            ResultActions stale = putAsAdmin(tenant, POLICIES + "/" + policy,
                    policyUpdateBody("Second", 12, "b", "[]", 0));

            // Assert: the edit is refused and the first title stays.
            stale.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("KAZ_STA_035"));
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE id = ?::uuid AND title = 'First'",
                    policy)).isEqualTo(1);
        }

        @Test
        @DisplayName("An edit of an unknown policy is refused with 404 KAZ_NOT_030")
        void unknownPolicy_isNotFound() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin edits a random ID.
            ResultActions edit = putAsAdmin(tenant, POLICIES + "/" + UUID.randomUUID(),
                    policyUpdateBody("x", 12, "b", "[]", 0));

            // Assert: the answer is 404 KAZ_NOT_030.
            edit.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("KAZ_NOT_030"));
        }
    }

    @Nested
    @DisplayName("Marking a policy reviewed")
    class ReviewPolicy {

        @Test
        @DisplayName("A review sets the last review to today and the next review to today plus the interval, and keeps the text")
        void review_movesBothDates() throws Exception {
            // Arrange: a policy of 12 months whose reviews are a year old.
            Tenant tenant = newTenant();
            String policy = createPolicy(tenant, "Access control");
            setReviewDates(policy, LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1));

            // Act: the admin marks it reviewed.
            ResultActions review = postAsAdmin(tenant, POLICIES + "/" + policy + "/review", "{\"version\":0}");

            // Assert: both dates moved, the text stayed and the version rose.
            review.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.lastReviewedOn").value(today().toString()))
                    .andExpect(jsonPath("$.data.nextReviewOn").value(today().plusMonths(12).toString()))
                    .andExpect(jsonPath("$.data.title").value("Access control"))
                    .andExpect(jsonPath("$.data.version").value(1));
        }

        @Test
        @DisplayName("A review with an old version is refused with 409 KAZ_STA_035 and the dates stay")
        void staleVersion_isRefused() throws Exception {
            // Arrange: a policy with old dates, edited once so version 0 is old.
            Tenant tenant = newTenant();
            String policy = createPolicy(tenant, "Access control");
            putAsAdmin(tenant, POLICIES + "/" + policy, policyUpdateBody("Access control", 12, "a", "[]", 0))
                    .andExpect(status().isOk());
            setReviewDates(policy, LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1));

            // Act: the admin reviews with version 0.
            ResultActions review = postAsAdmin(tenant, POLICIES + "/" + policy + "/review", "{\"version\":0}");

            // Assert: the review is refused and the dates are unchanged.
            review.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("KAZ_STA_035"));
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE id = ?::uuid "
                    + "AND last_reviewed_on = DATE '2025-01-01'", policy)).isEqualTo(1);
        }

        @Test
        @DisplayName("A review without a version is refused with 422 GEN_VAL_001")
        void missingVersion_isRefused() throws Exception {
            // Arrange: a policy.
            Tenant tenant = newTenant();
            String policy = createPolicy(tenant, "Access control");

            // Act: the admin posts an empty body.
            ResultActions review = postAsAdmin(tenant, POLICIES + "/" + policy + "/review", "{}");

            // Assert: the answer is 422 GEN_VAL_001.
            review.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }
    }

    @Nested
    @DisplayName("Listing the policies due for review")
    class ReviewDueFilter {

        @Test
        @DisplayName("reviewDue=true keeps the policies due today or earlier and leaves out the later ones, and no filter lists all")
        void reviewDue_comparesWithToday() throws Exception {
            // Arrange
            // Four policies: overdue, due today, due tomorrow and due next year.
            Tenant tenant = newTenant();
            String overdue = createPolicy(tenant, "Overdue");
            String dueToday = createPolicy(tenant, "Today");
            String tomorrow = createPolicy(tenant, "Tomorrow");
            createPolicy(tenant, "Later");
            LocalDate base = today().minusYears(2);
            setReviewDates(overdue, base, today().minusDays(1));
            setReviewDates(dueToday, base, today());
            setReviewDates(tomorrow, base, today().plusDays(1));

            // Act: the member lists with and without the filter, and with reviewDue=false.
            List<String> due = listedKeys(tenant, "?reviewDue=true");
            List<String> all = listedKeys(tenant, "");
            List<String> notFiltered = listedKeys(tenant, "?reviewDue=false");

            // Assert: only the overdue and the due-today policies are due; the other lists hold all four.
            assertThat(due).containsExactly("KPOL-01", "KPOL-02");
            assertThat(all).containsExactly("KPOL-01", "KPOL-02", "KPOL-03", "KPOL-04");
            assertThat(notFiltered).containsExactly("KPOL-01", "KPOL-02", "KPOL-03", "KPOL-04");
        }

        @Test
        @DisplayName("Marking an overdue policy reviewed takes it out of the review-due list")
        void reviewedPolicy_leavesTheDueList() throws Exception {
            // Arrange: an overdue policy.
            Tenant tenant = newTenant();
            String policy = createPolicy(tenant, "Overdue");
            setReviewDates(policy, today().minusYears(2), today().minusDays(1));
            List<String> before = listedKeys(tenant, "?reviewDue=true");

            // Act: the admin marks it reviewed.
            postAsAdmin(tenant, POLICIES + "/" + policy + "/review", "{\"version\":0}").andExpect(status().isOk());
            List<String> after = listedKeys(tenant, "?reviewDue=true");

            // Assert: it was listed and is not any more.
            assertThat(before).containsExactly("KPOL-01");
            assertThat(after).isEmpty();
        }
    }

    @Nested
    @DisplayName("The table checks")
    class TableChecks {

        private void assertRefused(Runnable insert, String constraint) {
            assertThatThrownBy(insert::run).isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining(constraint);
        }

        @Test
        @DisplayName("A review interval of 0 or 37 months is refused by compliance_policies_review_interval_months_ck")
        void intervalOutsideOneToThirtySix_isRefused() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();
            LocalDate last = today();

            // Act and assert: both intervals are refused by the check.
            assertRefused(() -> insertPolicyRow(tenant, 1, "KPOL-01", "t", "CISO", "b", 0, last, last.plusDays(1)),
                    "compliance_policies_review_interval_months_ck");
            assertRefused(() -> insertPolicyRow(tenant, 2, "KPOL-02", "t", "CISO", "b", 37, last, last.plusDays(1)),
                    "compliance_policies_review_interval_months_ck");
        }

        @Test
        @DisplayName("A next review on or before the last review is refused by compliance_policies_review_dates_ck")
        void nextReviewNotAfterLastReview_isRefused() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();
            LocalDate last = today();

            // Act and assert: the same day and an earlier day are both refused.
            assertRefused(() -> insertPolicyRow(tenant, 1, "KPOL-01", "t", "CISO", "b", 12, last, last),
                    "compliance_policies_review_dates_ck");
            assertRefused(() -> insertPolicyRow(tenant, 2, "KPOL-02", "t", "CISO", "b", 12, last, last.minusDays(1)),
                    "compliance_policies_review_dates_ck");
        }

        @Test
        @DisplayName("A blank title, owner role or body and a number below 1 are refused by their checks")
        void blankTextAndNumberBelowOne_areRefused() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();
            LocalDate last = today();
            LocalDate next = last.plusMonths(12);

            // Act and assert: each bad value is refused by its own check.
            assertRefused(() -> insertPolicyRow(tenant, 1, "KPOL-01", "  ", "CISO", "b", 12, last, next),
                    "compliance_policies_title_ck");
            assertRefused(() -> insertPolicyRow(tenant, 2, "KPOL-02", "t", "  ", "b", 12, last, next),
                    "compliance_policies_owner_role_ck");
            assertRefused(() -> insertPolicyRow(tenant, 3, "KPOL-03", "t", "CISO", "  ", 12, last, next),
                    "compliance_policies_body_ck");
            assertRefused(() -> insertPolicyRow(tenant, 0, "KPOL-00", "t", "CISO", "b", 12, last, next),
                    "compliance_policies_number_ck");
        }

        @Test
        @DisplayName("A body of 100001 characters is refused and one of 100000 is stored")
        void bodyLength_isBoundedAtOneHundredThousand() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();
            LocalDate last = today();
            LocalDate next = last.plusMonths(12);

            // Act: the longest allowed body is stored.
            insertPolicyRow(tenant, 1, "KPOL-01", "t", "CISO", "x".repeat(100000), 12, last, next);

            // Assert: it is stored, and one character more is refused.
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE organization_id = ?",
                    tenant.organization().getId())).isEqualTo(1);
            assertRefused(() -> insertPolicyRow(tenant, 2, "KPOL-02", "t", "CISO", "x".repeat(100001), 12, last, next),
                    "compliance_policies_body_ck");
        }

        @Test
        @DisplayName("A number or key used before, even by a deleted policy, is refused by the unique keys")
        void usedNumberOrKey_isRefusedEvenWhenDeleted() throws Exception {
            // Arrange: a policy that is soft deleted.
            Tenant tenant = newTenant();
            String policy = createPolicy(tenant, "One");
            mockMvc.perform(in(tenant, delete(POLICIES + "/" + policy), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk());
            LocalDate last = today();
            LocalDate next = last.plusMonths(12);

            // Act and assert: the same number and the same key are refused.
            assertRefused(() -> insertPolicyRow(tenant, 1, "KPOL-77", "t", "CISO", "b", 12, last, next),
                    "compliance_policies_organization_id_number_uk");
            assertRefused(() -> insertPolicyRow(tenant, 78, "KPOL-01", "t", "CISO", "b", 12, last, next),
                    "compliance_policies_organization_id_key_uk");
        }

        @Test
        @DisplayName("A policy key prefix in lower case and a negative counter are refused by the settings checks")
        void settingsChecks_refuseABadPrefixAndCounter() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act and assert: both settings rows are refused by their checks.
            assertRefused(() -> jdbcTemplate.update("INSERT INTO kazan.compliance_settings "
                            + "(organization_id, policy_key_prefix) VALUES (?, 'kpol')", tenant.organization().getId()),
                    "compliance_settings_policy_key_prefix_ck");
            assertRefused(() -> jdbcTemplate.update("INSERT INTO kazan.compliance_settings "
                            + "(organization_id, policy_key_counter) VALUES (?, -1)", tenant.organization().getId()),
                    "compliance_settings_policy_key_counter_ck");
        }
    }
}
