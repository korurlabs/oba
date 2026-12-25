package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Proves that creating an organization through the API gives it a chat space named after it with its Everyone
 * group assigned, and that the initial General channel goes into it while the purpose channels take none.
 *
 * Bigger picture:
 * A general channel without a space is refused by chat_channels_space_ck, so organization creation fails unless
 * the space exists before the initial channels.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Chat space of a new organization")
class ChatOrganizationSpaceIT extends ObaIntegrationTest {

    @Test
    @DisplayName("A new organization gets its space with the Everyone group and General goes into it")
    void createOrganization_createsTheSpaceWithEveryoneAndGeneralInIt() throws Exception {
        // Arrange
        User user = createUser();
        String name = "Created " + uniqueSuffix();

        // Act
        String body = mockMvc.perform(MockMvcRequestBuilders.post("/organizations").with(jwtOf(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        // Assert
        UUID organizationId = UUID.fromString(JsonPath.read(body, "$.data.id"));
        Map<String, Object> space = jdbcTemplate.queryForMap("SELECT id, name, position, created_by_id "
                + "FROM kazan.chat_spaces WHERE organization_id = ? AND deleted = FALSE", organizationId);
        assertEquals(name, space.get("name"));
        assertEquals(0, space.get("position"));
        assertNull(space.get("created_by_id"));
        long everyoneLinks = count("SELECT count(*) FROM kazan.chat_space_organization_groups l "
                + "JOIN shrine.organization_groups g ON g.id = l.group_id "
                + "WHERE l.space_id = ? AND g.type = 'EVERYONE'::shrine_organization_group_type_enum "
                + "AND g.organization_id = ?", space.get("id"), organizationId);
        assertEquals(1, everyoneLinks);
        List<Map<String, Object>> channels = jdbcTemplate.queryForList("SELECT purpose::text AS purpose, space_id "
                + "FROM kazan.chat_channels WHERE organization_id = ? ORDER BY created_at", organizationId);
        assertEquals("GENERAL", channels.get(0).get("purpose"));
        assertEquals(space.get("id"), channels.get(0).get("space_id"));
        assertNull(channels.get(1).get("space_id"));
        assertNull(channels.get(2).get("space_id"));
    }
}
