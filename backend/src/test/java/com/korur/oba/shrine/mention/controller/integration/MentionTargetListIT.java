package com.korur.oba.shrine.mention.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Runs the search for mention targets against the migrated PostgreSQL schema, with the access interceptor, the
 * real app grants and the real providers of users, tickets and policies.
 *
 * Bigger picture:
 * Only the real stack shows that a search never names something the caller cannot read: a ticket of a board they
 * are not on, anything of a closed app and anything of another organization.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Finding something to mention")
class MentionTargetListIT extends AbstractTenantIT {

    private static final String TARGETS = "/mentions/targets";
    private static final String TYPES = "$.data[*].type";
    private static final String IDS = "$.data[*].id";
    private static final String ERROR_CODE = "$.error.code";
    private static final String INVALID_FIELDS = "GEN_VAL_001";

    private Tenant tenant;
    // A signed-in MEMBER, so a board they create has neither the organization's OWNER nor anyone else on it.
    private Person author;

    /** A board with the sprint that holds its tickets. */
    private record Board(String id, String sprintId) {
    }

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        // The local part sorts before the "user" of the other members, so the author is the first member listed.
        author = signIn(tenant, "author");
    }

    @Nested
    @DisplayName("GET /mentions/targets")
    class ListMentionTargets {

        @Test
        @DisplayName("Results are grouped by type, at most the asked amount of each, with label, app and path")
        void moreMatchesThanTheAmount_areCutPerType() throws Exception {
            // Arrange: the organization has four members, and gets three tickets and three policies.
            Board board = aBoard(tenant, author);
            String firstTicket = aTicket(tenant, author, board, "First " + tenant.domain());
            String secondTicket = aTicket(tenant, author, board, "Second " + tenant.domain());
            aTicket(tenant, author, board, "Third " + tenant.domain());
            String firstPolicy = aPolicy(tenant, "First " + tenant.domain());
            String secondPolicy = aPolicy(tenant, "Second " + tenant.domain());
            aPolicy(tenant, "Third " + tenant.domain());

            // Act: the author asks for two of each.
            ResultActions answer = answerTo(aSearch().param("amount", "2"), author.jwt());

            // Assert
            // Two of each type, in the order of the types.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath(TYPES, contains("USER", "USER", "TICKET", "TICKET",
                            "COMPLIANCE_POLICY", "COMPLIANCE_POLICY")));
            // A member without a name shows the email, belongs to no app and links nowhere.
            answer.andExpect(jsonPath("$.data[0].id").value(author.userId()))
                    .andExpect(jsonPath("$.data[0].label").value(author.email()))
                    .andExpect(jsonPath("$.data[0].app").value(nullValue()))
                    .andExpect(jsonPath("$.data[0].path").value(""));
            // Tickets come by key and link into Kazan.
            answer.andExpect(jsonPath("$.data[2].label").value(firstTicket + " First " + tenant.domain()))
                    .andExpect(jsonPath("$.data[2].app").value("KAZAN"))
                    .andExpect(jsonPath("$.data[2].path").value("/ticket/" + firstTicket))
                    .andExpect(jsonPath("$.data[3].label").value(secondTicket + " Second " + tenant.domain()));
            // Policies come by number and link into the register.
            answer.andExpect(jsonPath("$.data[4].label").value(firstPolicy + " First " + tenant.domain()))
                    .andExpect(jsonPath("$.data[4].app").value("KAZAN"))
                    .andExpect(jsonPath("$.data[4].path").value("/compliance/policies/" + firstPolicy))
                    .andExpect(jsonPath("$.data[5].label").value(secondPolicy + " Second " + tenant.domain()));
        }

        @Test
        @DisplayName("Only the named types are searched, each once; an empty list of types means every type")
        void namedTypes_limitTheResults() throws Exception {
            // Arrange: one ticket and one policy beside the four members.
            aTicket(tenant, author, aBoard(tenant, author), "Keys " + tenant.domain());
            aPolicy(tenant, "Access " + tenant.domain());

            // Act: the author names two types, one of them twice, and then sends an empty list.
            ResultActions named = answerTo(aSearch().param("types", "COMPLIANCE_POLICY,TICKET,TICKET"), author.jwt());
            ResultActions empty = answerTo(aSearch().param("types", ""), author.jwt());

            // Assert
            // The order is that of the types, not the one asked in.
            named.andExpect(status().isOk())
                    .andExpect(jsonPath(TYPES, contains("TICKET", "COMPLIANCE_POLICY")));
            // Nothing is left out.
            empty.andExpect(status().isOk())
                    .andExpect(jsonPath(TYPES,
                            contains("USER", "USER", "USER", "USER", "TICKET", "COMPLIANCE_POLICY")));
        }

        @Test
        @DisplayName("A ticket is found only by members of its board, not by the organization's owner either")
        void ticketOfABoardTheCallerIsNotOn_isLeftOut() throws Exception {
            // Arrange: a ticket on the author's board, and another member who is not on it.
            String key = aTicket(tenant, author, aBoard(tenant, author), "Keys " + tenant.domain());
            Person outsider = signIn(tenant, "outsider");

            // Act: the author, the outsider and the owner search for tickets.
            ResultActions onTheBoard = answerTo(aSearch().param("types", "TICKET"), author.jwt());
            ResultActions offTheBoard = answerTo(aSearch().param("types", "TICKET"), outsider.jwt());
            ResultActions ownerOffTheBoard =
                    answerTo(aSearch().param("types", "TICKET"), jwtOf(tenant.owner().getUser()));

            // Assert
            onTheBoard.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].path", contains("/ticket/" + key)));
            offTheBoard.andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(0)));
            ownerOffTheBoard.andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(0)));
        }

        @Test
        @DisplayName("Once Kazan is closed to a member, only the types of other apps are found")
        void closedKazan_leavesOutTicketsAndPolicies() throws Exception {
            // Arrange: the author finds a ticket and a policy.
            aTicket(tenant, author, aBoard(tenant, author), "Keys " + tenant.domain());
            aPolicy(tenant, "Access " + tenant.domain());

            // Act: they search before and after the organization takes Kazan away.
            ResultActions whileOpen = answerTo(aSearch(), author.jwt());
            closeKazan();
            ResultActions afterClosing = answerTo(aSearch(), author.jwt());

            // Assert
            whileOpen.andExpect(status().isOk())
                    .andExpect(jsonPath(TYPES, hasItem("TICKET")))
                    .andExpect(jsonPath(TYPES, hasItem("COMPLIANCE_POLICY")));
            // The same request now returns the four members and nothing else.
            afterClosing.andExpect(status().isOk())
                    .andExpect(jsonPath(TYPES, contains("USER", "USER", "USER", "USER")));
        }

        @Test
        @DisplayName("A guest with Kazan open and on the board finds members, but no ticket and no policy")
        void guest_getsNoTicketAndNoPolicy() throws Exception {
            // Arrange: a ticket, a policy and a guest who is on the ticket's board.
            Board board = aBoard(tenant, author);
            aTicket(tenant, author, board, "Keys " + tenant.domain());
            aPolicy(tenant, "Access " + tenant.domain());
            User guest = createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.GUEST)
                    .getUser();
            jdbcTemplate.update("INSERT INTO kazan.board_members (id, role, board_id, user_id) VALUES "
                    + "(gen_random_uuid(), 'VIEWER'::kazan_board_member_role_enum, ?::uuid, ?)",
                    board.id(), guest.getId());

            // Act: the guest lists boards, searches everything and then asks for policies only.
            ResultActions boards = answerTo(get("/kazan/boards"), jwtOf(guest));
            ResultActions everything = answerTo(aSearch(), jwtOf(guest));
            ResultActions policies = answerTo(aSearch().param("types", "COMPLIANCE_POLICY"), jwtOf(guest));

            // Assert
            // Kazan is open to the guest.
            boards.andExpect(status().isOk());
            // The five members, and nothing from Kazan.
            everything.andExpect(status().isOk())
                    .andExpect(jsonPath(TYPES, contains("USER", "USER", "USER", "USER", "USER")));
            policies.andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(0)));
        }

        @Test
        @DisplayName("Nothing of another organization is found, also by a member of both")
        void matchesOfAnotherOrganization_areLeftOut() throws Exception {
            // Arrange: the author also joins a second organization.
            Tenant second = newTenant();
            createMember(second.organization(), author.user(), OrganizationMemberRole.MEMBER,
                    OrganizationMemberStatus.ACTIVE);
            // A ticket, a policy and a member there all match the first organization's domain.
            aTicket(second, author, aBoard(second, author), "Keys " + tenant.domain());
            aPolicy(second, "Access " + tenant.domain());
            String foreigner = createActiveMember(second.organization(), tenant.domain(),
                    OrganizationMemberRole.MEMBER).getUser().getId().toString();

            // Act: the author searches in the second organization and in the first.
            ResultActions there = mockMvc.perform(in(second, aSearch(), author.jwt(), null));
            ResultActions here = answerTo(aSearch(), author.jwt());

            // Assert
            // The matches exist where they belong.
            there.andExpect(status().isOk())
                    .andExpect(jsonPath(IDS, hasItem(foreigner)))
                    .andExpect(jsonPath(TYPES, hasItem("TICKET")))
                    .andExpect(jsonPath(TYPES, hasItem("COMPLIANCE_POLICY")));
            // The first organization shows its four members only.
            here.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(4)))
                    .andExpect(jsonPath(TYPES, everyItem(equalTo("USER"))))
                    .andExpect(jsonPath(IDS, not(hasItem(foreigner))));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.shrine.mention.controller.integration.MentionTargetListIT#invalidQueries")
        @DisplayName("A search text, amount or type outside the rules is refused")
        void invalidQuery_isRefused(String situation, String search, String name, String value) throws Exception {
            // Arrange: the query of this situation, where a null is a parameter left out.
            MockHttpServletRequestBuilder request = get(TARGETS);
            if (search != null) {
                request.param("search", search);
            }
            if (name != null) {
                request.param(name, value);
            }

            // Act: a member sends it.
            ResultActions answer = answerTo(request, author.jwt());

            // Assert
            answer.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath(ERROR_CODE).value(INVALID_FIELDS));
        }

        @Test
        @DisplayName("Thousands of empty types are refused with a single error")
        void thousandsOfEmptyTypes_areRefusedOnce() throws Exception {
            // Arrange: a value of nothing but commas.
            MockHttpServletRequestBuilder request = aSearch().param("types", ",".repeat(5000));

            // Act: a member sends it.
            ResultActions answer = answerTo(request, author.jwt());

            // Assert: the empty entries count as one.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath(ERROR_CODE).value(INVALID_FIELDS))
                    .andExpect(jsonPath("$.error.errorValues", aMapWithSize(1)))
                    .andExpect(jsonPath("$.error.errorValues", hasKey("types[]")));
        }
    }

    @Nested
    @DisplayName("Reaching the endpoint")
    class ReachingTheEndpoint {

        @Test
        @DisplayName("A request without the organization header is refused")
        void withoutOrganizationHeader_isRefused() throws Exception {
            // Act: a signed-in member names no organization.
            ResultActions answer = mockMvc.perform(aSearch().with(author.jwt()));

            // Assert
            answer.andExpect(status().isBadRequest()).andExpect(jsonPath(ERROR_CODE).value("GEN_API_007"));
        }

        @Test
        @DisplayName("A request without a token is refused")
        void withoutToken_isUnauthorized() throws Exception {
            // Act: nobody is signed in, and the organization is named.
            ResultActions answer = mockMvc.perform(aSearch().header("X-Organization-ID", tenant.id()));

            // Assert
            answer.andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("The owner of another organization is refused")
        void ownerOfAnotherOrganization_isRefused() throws Exception {
            // Arrange: a person who owns another organization and is no member of this one.
            User stranger = createActiveMember(createOrganization(), uniqueDomain(), OrganizationMemberRole.OWNER)
                    .getUser();

            // Act: they name this organization.
            ResultActions answer = answerTo(aSearch(), jwtOf(stranger));

            // Assert
            answer.andExpect(status().isForbidden()).andExpect(jsonPath(ERROR_CODE).value("ORG_SEC_001"));
        }
    }

    // The queries that break a rule: the situation, the search text, and one further parameter with its value.
    static List<Arguments> invalidQueries() {
        return List.of(
                Arguments.of("search missing", null, null, null),
                Arguments.of("search empty", "", null, null),
                Arguments.of("search blank", "   ", null, null),
                Arguments.of("one character", "a", null, null),
                Arguments.of("one character after a space", " a", null, null),
                Arguments.of("101 characters", "a".repeat(101), null, null),
                Arguments.of("a NUL character", "ab\u0000cd", null, null),
                Arguments.of("amount 0", "onboarding", "amount", "0"),
                Arguments.of("amount 21", "onboarding", "amount", "21"),
                Arguments.of("an unknown type", "onboarding", "types", "UNICORN"),
                Arguments.of("an empty type", "onboarding", "types", "TICKET,"),
                Arguments.of("5,000 commas as types", "onboarding", "types", ",".repeat(5000)));
    }

    // A search for the tenant's domain, which the emails of its members and the titles written here all hold.
    private MockHttpServletRequestBuilder aSearch() {
        return get(TARGETS).param("search", tenant.domain());
    }

    private ResultActions answerTo(MockHttpServletRequestBuilder request, RequestPostProcessor caller)
            throws Exception {
        return mockMvc.perform(in(tenant, request, caller, null));
    }

    // A board with one sprint; its creator is its only member.
    private Board aBoard(Tenant organization, Person creator) throws Exception {
        String prefix = "M" + uniqueSuffix().substring(0, 8).toUpperCase();
        String boardId = read(mockMvc.perform(in(organization, post("/kazan/boards"), creator.jwt(),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        String sprintId = read(mockMvc.perform(in(organization, post("/kazan/boards/" + boardId + "/sprints"),
                        creator.jwt(), "{\"name\":\"Sprint\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        return new Board(boardId, sprintId);
    }

    // Creates a ticket on the board and returns its key.
    private String aTicket(Tenant organization, Person creator, Board board, String title) throws Exception {
        return read(mockMvc.perform(in(organization, post("/kazan/boards/" + board.id() + "/tickets"), creator.jwt(),
                        "{\"title\":\"" + title + "\",\"type\":\"FEATURE\",\"priority\":\"MEDIUM\","
                                + "\"status\":\"TODO\",\"missionRank\":\"M\",\"sprintId\":\"" + board.sprintId()
                                + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.key");
    }

    // Creates a policy as the organization's admin, who also owns it, and returns its key.
    private String aPolicy(Tenant organization, String title) throws Exception {
        User admin = organization.admin().getUser();
        String body = "{\"title\":\"" + title + "\",\"ownerId\":\"" + admin.getId()
                + "\",\"body\":\"Protect information.\",\"controlIds\":[]}";
        return read(mockMvc.perform(in(organization, post("/kazan/compliance/policies"), jwtOf(admin), body))
                .andExpect(status().isCreated()).andReturn(), "$.data.key");
    }

    // Takes Kazan away from everyone but the owners of the test organization.
    private void closeKazan() {
        jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE WHERE organization_id = ? "
                + "AND app = 'KAZAN'::shrine_app_grant_app_enum", tenant.organization().getId());
    }
}
