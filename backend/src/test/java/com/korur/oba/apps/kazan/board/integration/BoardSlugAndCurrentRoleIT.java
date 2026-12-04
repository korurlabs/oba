package com.korur.oba.apps.kazan.board.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kaya.support.AbstractTenantIT;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The board list says the reader's role on every board, children included, so the sidebar needs no
 * member list per board; and a board resolves by its slug given as a query parameter, which no board
 * sub-resource route can take for a board id.
 */
class BoardSlugAndCurrentRoleIT extends AbstractTenantIT {

    private Tenant tenant;
    private Person owner;
    private Person viewer;
    private String parentId;
    private String parentSlug;
    private String childId;

    @BeforeEach
    void setUpBoards() throws Exception {
        tenant = newTenant();
        owner = signIn(tenant, "owner");
        viewer = signIn(tenant, "viewer");

        String prefix = "S" + uniqueSuffix().substring(0, 7).toUpperCase();
        MvcResult parent = mockMvc.perform(in(tenant, post("/kazan/boards"), owner.jwt(),
                "{\"name\":\"Slug " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn();
        parentId = read(parent, "$.data.id");
        parentSlug = read(parent, "$.data.slug");

        String childPrefix = "C" + uniqueSuffix().substring(0, 7).toUpperCase();
        childId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), owner.jwt(),
                "{\"name\":\"Child " + childPrefix + "\",\"prefix\":\"" + childPrefix + "\",\"parentBoardId\":\""
                        + parentId + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        for (String boardId : new String[] {parentId, childId}) {
            mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/members"), owner.jwt(),
                    "{\"userId\":\"" + viewer.userId() + "\",\"role\":\"VIEWER\"}"))
                    .andExpect(status().isCreated());
        }
    }

    @Test
    void boardList_saysTheReadersRoleOnEveryBoardAndChild() throws Exception {
        MvcResult asOwner = mockMvc.perform(in(tenant, get("/kazan/boards?includeChildren=true"), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        assertThat(roleOf(asOwner, parentId)).isEqualTo("OWNER");
        assertThat(childRoleOf(asOwner, parentId, childId)).isEqualTo("OWNER");

        MvcResult asViewer = mockMvc.perform(in(tenant, get("/kazan/boards?includeChildren=true"), viewer.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        assertThat(roleOf(asViewer, parentId)).isEqualTo("VIEWER");
        assertThat(childRoleOf(asViewer, parentId, childId)).isEqualTo("VIEWER");
    }

    @Test
    void flatBoardList_saysTheReadersRoleToo() throws Exception {
        MvcResult asViewer = mockMvc.perform(in(tenant, get("/kazan/boards"), viewer.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        assertThat(roleOf(asViewer, parentId)).isEqualTo("VIEWER");
        assertThat(roleOf(asViewer, childId)).isEqualTo("VIEWER");
    }

    @Test
    void slugAsQueryParameter_resolvesTheBoard() throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get("/kazan/boards/by-slug?slug=" + parentSlug), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        assertThat((String) read(result, "$.data.id")).isEqualTo(parentId);
    }

    @Test
    void slugNamedAfterABoardSubResource_asQueryParameter_isLookedUpAsASlug() throws Exception {
        // In the path, "projects" matches /kazan/boards/{boardId}/projects and fails as a board id.
        for (String slug : new String[] {"projects", "members", "labels"}) {
            MvcResult result = mockMvc.perform(in(tenant, get("/kazan/boards/by-slug?slug=" + slug), owner.jwt(), null))
                    .andExpect(status().isNotFound()).andReturn();
            assertThat(result.getResponse().getContentAsString()).as(slug).contains("KAZ_NOT_001");
        }
    }

    @Test
    void slugInThePath_stillResolvesForEarlierClients() throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get("/kazan/boards/by-slug/" + parentSlug), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        assertThat((String) read(result, "$.data.id")).isEqualTo(parentId);
    }

    private static String roleOf(MvcResult result, String boardId) throws Exception {
        return only(JsonPath.read(result.getResponse().getContentAsString(),
                "$.data[?(@.id == '" + boardId + "')].currentUserRole"));
    }

    private static String childRoleOf(MvcResult result, String parentId, String childId) throws Exception {
        return only(JsonPath.read(result.getResponse().getContentAsString(),
                "$.data[?(@.id == '" + parentId + "')].childBoards[?(@.id == '" + childId + "')].currentUserRole"));
    }

    private static String only(List<String> values) {
        assertThat(values).hasSize(1);
        return values.get(0);
    }
}
