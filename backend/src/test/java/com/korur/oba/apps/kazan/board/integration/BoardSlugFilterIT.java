package com.korur.oba.apps.kazan.board.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;
import java.util.Locale;

// 4. Internal
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.support.AbstractTenantIT;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The slug filter of the board list, which replaces the by-slug lookup: it matches the whole slug
 * with case ignored, finds child boards too, stays within the caller's boards of the request's
 * organization and combines with search; search stays partial and takes the LIKE wildcards literally.
 */
class BoardSlugFilterIT extends AbstractTenantIT {

    private static final String BOARDS = "/kazan/boards";

    private Tenant tenant;
    private Tenant otherTenant;
    private Person owner;
    private Person outsider;
    private String parentId;
    private String parentSlug;
    private String childId;
    private String childSlug;
    private String percentId;
    private String plainId;
    private String plainSlug;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        otherTenant = newTenant();
        owner = signIn(tenant, "owner");
        outsider = signIn(tenant, "outsider");
        // The owner sits in a second organization too, so a header of it must not reach the boards.
        createMember(otherTenant.organization(), owner.user(), OrganizationMemberRole.MEMBER,
                OrganizationMemberStatus.ACTIVE);

        String suffix = uniqueSuffix().substring(0, 6).toLowerCase(Locale.ROOT);
        MvcResult parent = createBoard("Slugfilter " + suffix, null);
        parentId = read(parent, "$.data.id");
        parentSlug = read(parent, "$.data.slug");
        MvcResult child = createBoard("Slugfilter " + suffix + " child", parentId);
        childId = read(child, "$.data.id");
        childSlug = read(child, "$.data.slug");
        percentId = read(createBoard("Rollout 100% " + suffix, null), "$.data.id");
        MvcResult plain = createBoard("Rollout 1000 " + suffix, null);
        plainId = read(plain, "$.data.id");
        plainSlug = read(plain, "$.data.slug");
    }

    @Test
    void slugFilter_inAnyCaseAndPadded_listsOnlyThatBoard() throws Exception {
        assertThat(ids(get(BOARDS).param("slug", parentSlug))).containsExactly(parentId);
        assertThat(ids(get(BOARDS).param("slug", "  " + parentSlug.toUpperCase(Locale.ROOT) + " ")))
                .containsExactly(parentId);
    }

    @Test
    void slugFilter_isExactSoNoPartOfASlugMatches() throws Exception {
        assertThat(ids(get(BOARDS).param("slug", parentSlug.substring(0, parentSlug.length() - 1)))).isEmpty();
        assertThat(ids(get(BOARDS).param("slug", parentSlug + "%"))).as("a wildcard is no wildcard").isEmpty();
        assertThat(ids(get(BOARDS).param("slug", "  "))).as("a blank slug is no filter")
                .contains(parentId, childId, percentId, plainId);
    }

    @Test
    void searchFilter_staysPartial() throws Exception {
        assertThat(ids(get(BOARDS).param("search", "slugfilter")))
                .containsExactlyInAnyOrder(parentId, childId);
    }

    @Test
    void slugFilter_findsAChildBoardFlatAndInTheTree() throws Exception {
        assertThat(ids(get(BOARDS).param("slug", childSlug))).containsExactly(childId);
        assertThat(ids(get(BOARDS).param("slug", childSlug).param("includeChildren", "true")))
                .containsExactly(childId);
    }

    @Test
    void slugFilter_namedAfterABoardSubResource_isASlugLikeAnyOther() throws Exception {
        for (String slug : new String[] {"projects", "members", "labels"}) {
            assertThat(ids(get(BOARDS).param("slug", slug))).as(slug).isEmpty();
        }
    }

    @Test
    void slugFilter_ofADeletedBoard_listsNothing() throws Exception {
        assertThat(ids(get(BOARDS).param("slug", plainSlug))).containsExactly(plainId);
        mockMvc.perform(in(tenant, delete(BOARDS + "/" + plainId), owner.jwt(), null))
                .andExpect(status().isOk());
        assertThat(ids(get(BOARDS).param("slug", plainSlug))).isEmpty();
    }

    @Test
    void slugFilter_ofAnotherOrganizationOrABoardTheCallerIsNotOn_listsNothing() throws Exception {
        MvcResult other = mockMvc.perform(in(otherTenant, get(BOARDS).param("slug", parentSlug), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        assertThat(idsOf(other)).isEmpty();

        MvcResult notOnTheBoard = mockMvc.perform(in(tenant, get(BOARDS).param("slug", parentSlug), outsider.jwt(),
                        null))
                .andExpect(status().isOk()).andReturn();
        assertThat(idsOf(notOnTheBoard)).isEmpty();
    }

    @Test
    void slugFilter_combinesWithSearchWithAnd() throws Exception {
        assertThat(ids(get(BOARDS).param("slug", parentSlug).param("search", "slugfilter")))
                .containsExactly(parentId);
        assertThat(ids(get(BOARDS).param("slug", parentSlug).param("search", "rollout"))).isEmpty();
    }

    @Test
    void slugFilter_longerThanAStoredSlug_answers422() throws Exception {
        mockMvc.perform(in(tenant, get(BOARDS).param("slug", "s".repeat(81)), owner.jwt(), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    void searchFilter_takesLikeWildcardsLiterally() throws Exception {
        assertThat(ids(get(BOARDS).param("search", "100%"))).containsExactly(percentId);
        assertThat(ids(get(BOARDS).param("search", "rollout_1"))).as("an underscore is not a wildcard").isEmpty();
        assertThat(ids(get(BOARDS).param("search", "ROLLOUT 10"))).as("case ignored")
                .containsExactlyInAnyOrder(percentId, plainId);
    }

    private List<String> ids(MockHttpServletRequestBuilder request) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, request, owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        return idsOf(result);
    }

    private static List<String> idsOf(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].id");
    }

    private MvcResult createBoard(String name, String parentBoardId) throws Exception {
        String prefix = "B" + uniqueSuffix().substring(0, 6).toUpperCase(Locale.ROOT);
        String parent = parentBoardId == null ? "" : ",\"parentBoardId\":\"" + parentBoardId + "\"";
        return mockMvc.perform(in(tenant, post(BOARDS), owner.jwt(),
                        "{\"name\":\"" + name + "\",\"prefix\":\"" + prefix + "\"" + parent + "}"))
                .andExpect(status().is2xxSuccessful()).andReturn();
    }
}
