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

// 2. Third-party
import org.awaitility.Awaitility;

// 3. Java SDK
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.enums.MentionEntityType;

import static com.korur.oba.shrine.mention.mock_data.MentionMocks.entityToken;
import static com.korur.oba.shrine.mention.mock_data.MentionMocks.userToken;

/**
 * Purpose:
 * Pins the policy endpoints against the migrated database: a member reads and an admin writes, a create takes the
 * next KPOL key, an edit overwrites the text and the control links, a delete hides the policy but never frees its
 * number, every read names the owner with the owner's positions, the list filters by owner, and the table checks
 * refuse rows the application would never write.
 *
 * Bigger picture:
 * The policy register is what an organization shows an ISO/IEC 27001 auditor as its written policies (A.5.1), so
 * a key handed out stays that policy's key and a member can read but never change the register.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-22
 */
class CompliancePolicyControllerIT extends AbstractComplianceRegisterIT {

    // Endpoint of the policy register.
    private static final String POLICIES = "/kazan/compliance/policies";

    /**
     * Purpose:
     * Builds the JSON body of a policy create request owned by the tenant's admin, with a short Markdown body.
     *
     * Bigger picture:
     * Every test needs a valid policy; only the title and the controls differ.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param tenant the organization whose admin owns the policy
     * @param title the title, sent as given
     * @param controlIds the JSON array of control IDs
     * @return the JSON body
     */
    private static String policyBody(Tenant tenant, String title, String controlIds) {
        return ("{\"title\":\"%s\",\"ownerId\":\"%s\","
                + "\"body\":\"## Purpose\\n\\nProtect information.\",\"controlIds\":%s}")
                .formatted(title, tenant.admin().getUser().getId(), controlIds);
    }

    /**
     * Purpose:
     * Builds the JSON body of a policy update request.
     *
     * Bigger picture:
     * An update is the full new state plus the version the client read; the tenant's admin owns the policy.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-19
     * @param tenant the organization whose admin owns the policy
     * @param title the new title
     * @param body the new Markdown body
     * @param controlIds the JSON array of control IDs
     * @param version the version the client read
     * @return the JSON body
     */
    private static String policyUpdateBody(Tenant tenant, String title, String body, String controlIds, long version) {
        return ("{\"title\":\"%s\",\"ownerId\":\"%s\",\"body\":\"%s\","
                + "\"controlIds\":%s,\"version\":%d}")
                .formatted(title, tenant.admin().getUser().getId(), body, controlIds, version);
    }

    /**
     * Purpose:
     * Creates a policy through the API as the admin and returns its ID.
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
        return createdId(postAsAdmin(tenant, POLICIES, policyBody(tenant, title, "[]")));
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
     * @param body the body
     */
    private void insertPolicyRow(Tenant tenant, int number, String key, String title, String body) {
        jdbcTemplate.update("INSERT INTO kazan.compliance_policies (organization_id, number, key, title, owner_id, "
                        + "body) VALUES (?, ?, ?, ?, ?, ?)",
                tenant.organization().getId(), number, key, title, tenant.admin().getUser().getId(), body);
    }

    // Creates a policy with the given text through the API as the admin and returns its ID.
    private String createPolicyWithText(Tenant tenant, String text) throws Exception {
        return createdId(postAsAdmin(tenant, POLICIES,
                "{\"title\":\"Mentions\",\"ownerId\":\"%s\",\"body\":\"%s\",\"controlIds\":[]}"
                        .formatted(tenant.admin().getUser().getId(), text)));
    }

    // Saves the policy again with the given text, based on the given version.
    private void savePolicyText(Tenant tenant, String policyId, String text, long version) throws Exception {
        putAsAdmin(tenant, POLICIES + "/" + policyId, policyUpdateBody(tenant, "Mentions", text, "[]", version))
                .andExpect(status().isOk());
    }

    // A ticket on the member's board that the admin may read too, so the admin's mention of it is kept.
    private UUID createTicketTheAdminReads(Tenant tenant) throws Exception {
        UUID ticketId = createTicketOnTheMembersBoard(tenant);
        joinBoardOfTicket(ticketId, tenant.admin().getUser().getId());
        return ticketId;
    }

    // What the member, who is on the ticket's board, sees under "Mentioned in" of the ticket.
    private ResultActions mentionedInTicket(Tenant tenant, UUID ticketId) throws Exception {
        return mockMvc.perform(in(tenant, get("/mentions/mentioned-in?type=TICKET&id=" + ticketId),
                jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk());
    }

    // The stored targets of a policy, each as TYPE:id.
    private List<String> storedTargets(Tenant tenant, String policyId) {
        return jdbcTemplate.queryForList("SELECT target_type || ':' || target_id FROM shrine.entity_mentions "
                        + "WHERE organization_id = ? AND source_type = 'COMPLIANCE_POLICY' AND source_id = ?::uuid",
                String.class, tenant.organization().getId(), policyId);
    }

    // How many notifications about a mention the user has.
    private long mentionNotices(Tenant tenant, UUID recipientId) {
        return count("SELECT count(*) FROM shrine.inbox_notifications WHERE organization_id = ? "
                + "AND recipient_id = ? AND kind::text = 'MENTIONED'", tenant.organization().getId(), recipientId);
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
        @DisplayName("A member who creates, edits or deletes a policy is refused with 403 ORG_SEC_003 and the policy stays unchanged")
        void memberWrites_areForbidden() throws Exception {
            // Arrange: a new organization with one policy.
            Tenant tenant = newTenant();
            String policy = createPolicy(tenant, "Access control");

            // Act: the member tries all three writes.
            ResultActions create = mockMvc.perform(in(tenant, post(POLICIES), jwtOf(tenant.member().getUser()),
                    policyBody(tenant, "Second", "[]")));
            ResultActions update = mockMvc.perform(in(tenant, put(POLICIES + "/" + policy),
                    jwtOf(tenant.member().getUser()), policyUpdateBody(tenant, "Changed", "text", "[]", 0)));
            ResultActions removal = mockMvc.perform(in(tenant, delete(POLICIES + "/" + policy),
                    jwtOf(tenant.member().getUser()), null));

            // Assert: every write answers 403 and the register still holds the one unchanged, undeleted policy.
            create.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
            update.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
            removal.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE organization_id = ?",
                    tenant.organization().getId())).isEqualTo(1);
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE id = ?::uuid "
                    + "AND title = 'Access control' AND version = 0 AND NOT deleted", policy)).isEqualTo(1);
        }

        @Test
        @DisplayName("An admin creates, edits and deletes a policy, and each write answers 2xx")
        void admin_writesAllThree() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin creates, edits and deletes in turn.
            String policy = createPolicy(tenant, "Access control");
            ResultActions update = putAsAdmin(tenant, POLICIES + "/" + policy,
                    policyUpdateBody(tenant, "Access control v2", "new", "[]", 0));
            long versionAfterUpdate = versionIn(update);
            ResultActions removal = mockMvc.perform(in(tenant, delete(POLICIES + "/" + policy),
                    jwtOf(tenant.admin().getUser()), null));

            // Assert: the edit raised the version and the delete answered 200.
            assertThat(versionAfterUpdate).isGreaterThan(0);
            removal.andExpect(status().isOk());
        }
    }

    @Nested
    @DisplayName("Creating a policy")
    class CreatePolicy {

        @Test
        @DisplayName("A valid policy takes KPOL-01 and a stripped title")
        void validPolicy_takesTheFirstKeyAndAStrippedTitle() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin creates a policy with a padded title.
            ResultActions creation = postAsAdmin(tenant, POLICIES, policyBody(tenant, "  Access control  ", "[]"));

            // Assert: the answer carries the key and the stripped title, and the row is stored with them.
            creation.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.key").value("KPOL-01"))
                    .andExpect(jsonPath("$.data.number").value(1))
                    .andExpect(jsonPath("$.data.title").value("Access control"))
                    .andExpect(jsonPath("$.data.version").value(0));
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE organization_id = ? "
                    + "AND key = 'KPOL-01' AND title = 'Access control'",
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
            ResultActions linked = postAsAdmin(tenant, POLICIES, policyBody(tenant, "Linked", idArray(ownControl)));
            ResultActions foreign = postAsAdmin(tenant, POLICIES, policyBody(tenant, "Foreign", idArray(foreignControl)));

            // Assert: the own control is linked and the foreign one is refused without using a number.
            linked.andExpect(status().isCreated()).andExpect(jsonPath("$.data.controlIds[0]").value(ownControl));
            foreign.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_076"));
            assertThat(count("SELECT counter FROM shrine.key_sequences WHERE organization_id = ? AND kind = 'POLICY'",
                    tenant.organization().getId())).isEqualTo(1);
        }

        @Test
        @DisplayName("An owner who is a member of another organization is refused with 422 KAZ_VAL_111 naming the owner")
        void owner_ofAnotherOrganization_isRefused() throws Exception {
            // Arrange: two organizations; the owner is the other organization's admin.
            Tenant tenant = newTenant();
            Tenant other = newTenant();

            // Act: the admin creates a policy owned by the other organization's admin.
            ResultActions foreign = postAsAdmin(tenant, POLICIES, policyBody(other, "Foreign owner", "[]"));

            // Assert: the owner is refused, named in the error values, and nothing is stored.
            foreign.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_111"))
                    .andExpect(jsonPath("$.error.errorValues.ownerId")
                            .value(other.admin().getUser().getId().toString()));
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE organization_id = ?",
                    tenant.organization().getId())).isZero();
        }

        @Test
        @DisplayName("A blank title and a missing control list are refused with 422 GEN_VAL_001")
        void invalidRequest_isRefused() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin posts the invalid requests.
            ResultActions blank = postAsAdmin(tenant, POLICIES, policyBody(tenant, "   ", "[]"));
            ResultActions noControls = postAsAdmin(tenant, POLICIES,
                    "{\"title\":\"x\",\"ownerId\":\"" + tenant.admin().getUser().getId() + "\",\"body\":\"b\"}");

            // Assert: both answer 422 and nothing is stored.
            blank.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            noControls.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE organization_id = ?",
                    tenant.organization().getId())).isZero();
        }

        @Test
        @DisplayName("A policy without an owner is refused with 422 GEN_VAL_001")
        void missingOwner_isRefused() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin posts a policy with no ownerId.
            ResultActions noOwner = postAsAdmin(tenant, POLICIES, "{\"title\":\"x\",\"body\":\"b\",\"controlIds\":[]}");

            // Assert: the request answers 422 and nothing is stored.
            noOwner.andExpect(status().isUnprocessableEntity())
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
            ResultActions second = postAsAdmin(tenant, POLICIES, policyBody(tenant, "Two", "[]"));
            putAsAdmin(tenant, keySequences(tenant), prefixBody("POLICY", "POLX"))
                    .andExpect(status().isOk());

            // Act: the admin creates a third policy.
            ResultActions third = postAsAdmin(tenant, POLICIES, policyBody(tenant, "Three", "[]"));

            // Assert: the second kept KPOL-02, the third takes POLX-03 and the counter stands at 3.
            second.andExpect(jsonPath("$.data.key").value("KPOL-02"));
            third.andExpect(jsonPath("$.data.key").value("POLX-03"));
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE organization_id = ? "
                    + "AND key = 'KPOL-01'", tenant.organization().getId())).isEqualTo(1);
            assertThat(count("SELECT counter FROM shrine.key_sequences WHERE organization_id = ? AND kind = 'POLICY'",
                    tenant.organization().getId())).isEqualTo(3);
        }

        @Test
        @DisplayName("Two organizations each start at KPOL-01, because the counter belongs to the organization")
        void counters_areSeparatePerOrganization() throws Exception {
            // Arrange: two new organizations.
            Tenant first = newTenant();
            Tenant second = newTenant();

            // Act: each admin creates a policy.
            ResultActions firstPolicy = postAsAdmin(first, POLICIES, policyBody(first, "A", "[]"));
            ResultActions secondPolicy = postAsAdmin(second, POLICIES, policyBody(second, "B", "[]"));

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
            ResultActions next = postAsAdmin(tenant, POLICIES, policyBody(tenant, "Two", "[]"));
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
        @DisplayName("An edit overwrites the title and text and links the controls, and the key stays")
        void edit_overwritesTheTextAndLinksTheControls() throws Exception {
            // Arrange: a policy and one control.
            Tenant tenant = newTenant();
            String policy = createPolicy(tenant, "Access control");
            String control = createControl(tenant, "Access");

            // Act: the admin changes the title and the body, and links the control.
            ResultActions edit = putAsAdmin(tenant, POLICIES + "/" + policy,
                    policyUpdateBody(tenant, "Access policy", "Rewritten", idArray(control), 0));

            // Assert: the key stays, the text and links change and the version rose.
            edit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.key").value("KPOL-01"))
                    .andExpect(jsonPath("$.data.title").value("Access policy"))
                    .andExpect(jsonPath("$.data.body").value("Rewritten"))
                    .andExpect(jsonPath("$.data.controlIds[0]").value(control))
                    .andExpect(jsonPath("$.data.version").value(1));
        }

        @Test
        @DisplayName("An edit with an empty control list removes the links")
        void emptyControlList_removesTheLinks() throws Exception {
            // Arrange: a policy linked to one control.
            Tenant tenant = newTenant();
            String control = createControl(tenant, "Access");
            String policy = createdId(postAsAdmin(tenant, POLICIES, policyBody(tenant, "Linked", idArray(control))));

            // Act: the admin saves it with no controls.
            ResultActions edit = putAsAdmin(tenant, POLICIES + "/" + policy,
                    policyUpdateBody(tenant, "Linked", "text", "[]", 0));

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
            putAsAdmin(tenant, POLICIES + "/" + policy, policyUpdateBody(tenant, "First", "a", "[]", 0))
                    .andExpect(status().isOk());

            // Act: a second client saves with version 0.
            ResultActions stale = putAsAdmin(tenant, POLICIES + "/" + policy,
                    policyUpdateBody(tenant, "Second", "b", "[]", 0));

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
                    policyUpdateBody(tenant, "x", "b", "[]", 0));

            // Assert: the answer is 404 KAZ_NOT_030.
            edit.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("KAZ_NOT_030"));
        }
    }

    @Nested
    @DisplayName("Reading the owner of a policy")
    class Owner {

        /**
         * Purpose:
         * Creates KPOL-01 and KPOL-02, owned by the admin, and KPOL-03, handed to the tenant's OWNER Ada, a CISO.
         *
         * Bigger picture:
         * Two owners, one with a position and one without, cover the owner filter and the owner shown on a row and
         * on the detail in one setup.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         * @param tenant the organization and its members
         * @return the ID of KPOL-03
         * @throws Exception if the request cannot be performed
         */
        private String seedTwoOwners(Tenant tenant) throws Exception {
            createPolicy(tenant, "Access control");
            createPolicy(tenant, "Backup");
            String adasPolicy = createPolicy(tenant, "Access review");
            jdbcTemplate.update("UPDATE shrine.users SET first_name = 'Ada', last_name = 'Lovelace' WHERE id = ?",
                    tenant.owner().getUser().getId());
            jdbcTemplate.update("INSERT INTO shrine.organization_member_positions (member_id, position) "
                    + "VALUES (?, 'CISO'::shrine_organization_member_position_enum)", tenant.owner().getId());
            jdbcTemplate.update("UPDATE kazan.compliance_policies SET owner_id = ? WHERE id = ?::uuid",
                    tenant.owner().getUser().getId(), adasPolicy);
            return adasPolicy;
        }

        @Test
        @DisplayName("ownerId keeps the policies that member owns, alone and combined with search; an unknown member owns none")
        void ownerIdFilter_keepsThePoliciesOfThatMember() throws Exception {
            // Arrange: the admin owns KPOL-01 and KPOL-02, Ada owns KPOL-03.
            Tenant tenant = newTenant();
            seedTwoOwners(tenant);
            String ada = tenant.owner().getUser().getId().toString();
            String admin = tenant.admin().getUser().getId().toString();

            // Act: a member filters the register by owner.
            List<String> policiesOfAda = listedKeys(tenant, "?ownerId=" + ada);
            List<String> policiesOfTheAdmin = listedKeys(tenant, "?ownerId=" + admin);
            List<String> accessPoliciesOfTheAdmin = listedKeys(tenant, "?ownerId=" + admin + "&search=access");
            List<String> policiesOfAnUnknownMember = listedKeys(tenant, "?ownerId=" + UUID.randomUUID());

            // Assert
            // Each owner sees only their own policies.
            assertThat(policiesOfAda).containsExactly("KPOL-03");
            assertThat(policiesOfTheAdmin).containsExactly("KPOL-01", "KPOL-02");
            // The owner filter combines with the search: KPOL-03 matches "access" but belongs to Ada.
            assertThat(accessPoliciesOfTheAdmin).containsExactly("KPOL-01");
            // A member who owns nothing gets an empty list.
            assertThat(policiesOfAnUnknownMember).isEmpty();
        }

        @Test
        @DisplayName("Every row and the detail name the owner with the positions of the owner's membership")
        void everyRowAndTheDetail_nameTheOwnerAndPositions() throws Exception {
            // Arrange: the admin owns KPOL-01 and KPOL-02 and holds no position; Ada, the CISO, owns KPOL-03.
            Tenant tenant = newTenant();
            String adasPolicy = seedTwoOwners(tenant);
            String ada = tenant.owner().getUser().getId().toString();
            String admin = tenant.admin().getUser().getId().toString();

            // Act and Assert
            // The list names each row's owner and positions, and no longer carries a bare owner id.
            mockMvc.perform(in(tenant, get(POLICIES), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].owner.id").value(admin))
                    .andExpect(jsonPath("$.data[0].ownerPositions").isArray())
                    .andExpect(jsonPath("$.data[0].ownerPositions").isEmpty())
                    .andExpect(jsonPath("$.data[0].ownerId").doesNotExist())
                    .andExpect(jsonPath("$.data[2].key").value("KPOL-03"))
                    .andExpect(jsonPath("$.data[2].owner.id").value(ada))
                    .andExpect(jsonPath("$.data[2].owner.firstName").value("Ada"))
                    .andExpect(jsonPath("$.data[2].owner.lastName").value("Lovelace"))
                    .andExpect(jsonPath("$.data[2].ownerPositions.length()").value(1))
                    .andExpect(jsonPath("$.data[2].ownerPositions[0]").value("CISO"));
            // The detail of KPOL-03 names the same owner and position.
            mockMvc.perform(in(tenant, get(POLICIES + "/" + adasPolicy), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.owner.id").value(ada))
                    .andExpect(jsonPath("$.data.owner.firstName").value("Ada"))
                    .andExpect(jsonPath("$.data.ownerPositions[0]").value("CISO"));
        }
    }

    @Nested
    @DisplayName("Mentions in a policy")
    class Mentions {

        @Test
        @DisplayName("A ticket mentioned in a new policy lists the policy until an edit removes the mention")
        void mentionOnCreate_isListedUntilAnEditRemovesIt() throws Exception {
            // Arrange: a ticket the admin can read.
            Tenant tenant = newTenant();
            UUID ticket = createTicketTheAdminReads(tenant);

            // Act: the admin records a policy that mentions it.
            String policy = createPolicyWithText(tenant, "See " + entityToken(MentionEntityType.TICKET, ticket));

            // Assert: the policy is listed, and no longer after its text loses the token.
            mentionedInTicket(tenant, ticket).andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].source.id").value(policy));
            savePolicyText(tenant, policy, "No mention", 0);
            mentionedInTicket(tenant, ticket).andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        @DisplayName("A mention added by an edit is listed under the ticket")
        void mentionAddedByAnEdit_isListed() throws Exception {
            // Arrange: a policy without a mention.
            Tenant tenant = newTenant();
            UUID ticket = createTicketTheAdminReads(tenant);
            String policy = createPolicyWithText(tenant, "No mention");

            // Act: the admin adds the token.
            savePolicyText(tenant, policy, "See " + entityToken(MentionEntityType.TICKET, ticket), 0);

            // Assert: the ticket lists the policy.
            mentionedInTicket(tenant, ticket).andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].source.id").value(policy));
        }

        @Test
        @DisplayName("A deleted policy is hidden under its target and its mention rows stay")
        void deletedPolicy_isHiddenAndKeepsItsRows() throws Exception {
            // Arrange: a policy that is listed under a ticket.
            Tenant tenant = newTenant();
            UUID ticket = createTicketTheAdminReads(tenant);
            String policy = createPolicyWithText(tenant, entityToken(MentionEntityType.TICKET, ticket));
            mentionedInTicket(tenant, ticket).andExpect(jsonPath("$.data.length()").value(1));

            // Act: the admin deletes the policy.
            mockMvc.perform(in(tenant, delete(POLICIES + "/" + policy), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk());

            // Assert: the ticket no longer lists the policy, and the mention is still stored.
            mentionedInTicket(tenant, ticket).andExpect(jsonPath("$.data.length()").value(0));
            assertThat(storedTargets(tenant, policy)).containsExactly("TICKET:" + ticket);
        }

        @Test
        @DisplayName("A member named in a policy is told once, and saving the same text again tells nobody")
        void namedMember_isToldOnce() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();
            UUID member = tenant.member().getUser().getId();
            String text = "Ask " + userToken(member);

            // Act: the admin names the member in a new policy.
            String policy = createPolicyWithText(tenant, text);

            // Assert: one notification arrives, and two seconds after the second save it is still the only one.
            Awaitility.await().atMost(Duration.ofSeconds(10))
                    .untilAsserted(() -> assertThat(mentionNotices(tenant, member)).isEqualTo(1));
            savePolicyText(tenant, policy, text, 0);
            Awaitility.await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5))
                    .untilAsserted(() -> assertThat(mentionNotices(tenant, member)).isEqualTo(1));
        }

        @Test
        @DisplayName("A ticket the admin cannot read is dropped, the save succeeds and a readable target is stored")
        void unreadableTicket_isDroppedAndTheRestIsStored() throws Exception {
            // Arrange: the admin is not on the ticket's board.
            Tenant tenant = newTenant();
            UUID ticket = createTicketOnTheMembersBoard(tenant);
            UUID member = tenant.member().getUser().getId();

            // Act: the create, which answers 201, names the ticket and the member.
            String policy = createPolicyWithText(tenant,
                    entityToken(MentionEntityType.TICKET, ticket) + " " + userToken(member));

            // Assert: only the mention of the member is stored.
            assertThat(storedTargets(tenant, policy)).containsExactly("USER:" + member);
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
        @DisplayName("A blank title or body and a number below 1 are refused by their checks")
        void blankTextAndNumberBelowOne_areRefused() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act and assert: each bad value is refused by its own check.
            assertRefused(() -> insertPolicyRow(tenant, 1, "KPOL-01", "  ", "b"),
                    "compliance_policies_title_ck");
            assertRefused(() -> insertPolicyRow(tenant, 3, "KPOL-03", "t", "  "),
                    "compliance_policies_body_ck");
            assertRefused(() -> insertPolicyRow(tenant, 0, "KPOL-00", "t", "b"),
                    "compliance_policies_number_ck");
        }

        @Test
        @DisplayName("A body of 100001 characters is refused and one of 100000 is stored")
        void bodyLength_isBoundedAtOneHundredThousand() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the longest allowed body is stored.
            insertPolicyRow(tenant, 1, "KPOL-01", "t", "x".repeat(100000));

            // Assert: it is stored, and one character more is refused.
            assertThat(count("SELECT count(*) FROM kazan.compliance_policies WHERE organization_id = ?",
                    tenant.organization().getId())).isEqualTo(1);
            assertRefused(() -> insertPolicyRow(tenant, 2, "KPOL-02", "t", "x".repeat(100001)),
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

            // Act and assert: the same number and the same key are refused.
            assertRefused(() -> insertPolicyRow(tenant, 1, "KPOL-77", "t", "b"),
                    "compliance_policies_organization_id_number_uk");
            assertRefused(() -> insertPolicyRow(tenant, 78, "KPOL-01", "t", "b"),
                    "compliance_policies_organization_id_key_uk");
        }

        @Test
        @DisplayName("A policy key prefix in lower case and a negative counter are refused by the key sequence checks")
        void settingsChecks_refuseABadPrefixAndCounter() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act and assert: both rows are refused by their checks.
            assertRefused(() -> jdbcTemplate.update("INSERT INTO shrine.key_sequences "
                            + "(organization_id, kind, prefix) VALUES (?, 'POLICY', 'kpol')",
                            tenant.organization().getId()),
                    "key_sequences_prefix_ck");
            assertRefused(() -> jdbcTemplate.update("INSERT INTO shrine.key_sequences "
                            + "(organization_id, kind, prefix, counter) VALUES (?, 'POLICY', 'KPOL', -1)",
                            tenant.organization().getId()),
                    "key_sequences_counter_ck");
        }
    }
}
