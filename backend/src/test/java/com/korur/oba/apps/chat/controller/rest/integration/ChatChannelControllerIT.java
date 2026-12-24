package com.korur.oba.apps.chat.controller.rest.integration;

// 1. Framework-level
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Checks over HTTP which visibility a channel create or update accepts: none or PUBLIC is taken and
 * gives a public channel, PRIVATE is no longer a value and is refused as a malformed body, and DIRECT
 * is refused because direct messages and group chats have their own endpoints.
 *
 * Bigger picture:
 * The request records still carry the visibility for clients that send it. The refusal of PRIVATE
 * comes from reading the body into the enum, before the service runs, so only a request through the
 * real message converters and exception handler shows it. A new general channel's place in its space
 * is checked here too, since the response carries it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
class ChatChannelControllerIT extends AbstractTenantIT {

    private static final String CHANNELS_PATH = "/chat/channels";
    private static final String DIRECT_NOT_ALLOWED = "KAZ_VAL_065";

    private Tenant tenant;
    private RequestPostProcessor owner;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        owner = jwtOf(tenant.owner().getUser());
    }

    // The body of a general channel with a fresh name and the given visibility field, or none.
    private static String aChannelBody(String visibilityField) {
        return "{\"name\":\"release" + uniqueSuffix().substring(0, 8) + "\"," + visibilityField
                + "\"purpose\":\"GENERAL\"}";
    }

    // A public general channel of the tenant, created by the owner; returns its ID.
    private String aPublicChannel() throws Exception {
        return read(mockMvc.perform(in(tenant, post(CHANNELS_PATH), owner, aChannelBody("\"visibility\":\"PUBLIC\",")))
                .andExpect(status().isCreated())
                .andReturn(), "$.data.id");
    }

    @Nested
    @DisplayName("Creating a channel")
    class CreateChannel {

        @Test
        @DisplayName("A create without a visibility gives a public channel")
        void withoutVisibility_createsAPublicChannel() throws Exception {
            // Act and Assert: the owner creates a channel without a visibility and gets a public one.
            mockMvc.perform(in(tenant, post(CHANNELS_PATH), owner, aChannelBody("")))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.visibility").value("PUBLIC"));
        }

        @Test
        @DisplayName("A create asking for a private channel is refused as a malformed body")
        void privateVisibility_isRefusedWith400() throws Exception {
            // Act and Assert: the owner asks for PRIVATE and gets 400.
            mockMvc.perform(in(tenant, post(CHANNELS_PATH), owner, aChannelBody("\"visibility\":\"PRIVATE\",")))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("A create asking for a direct conversation is refused")
        void directVisibility_isRefusedWith422() throws Exception {
            // Act and Assert: the owner asks for DIRECT and gets 422 KAZ_VAL_065.
            mockMvc.perform(in(tenant, post(CHANNELS_PATH), owner, aChannelBody("\"visibility\":\"DIRECT\",")))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value(DIRECT_NOT_ALLOWED));
        }

        @Test
        @DisplayName("A new general channel is placed after the last ungrouped channel of its space")
        void secondChannel_isPlacedAfterTheFirst() throws Exception {
            // Arrange: the owner creates a first channel in the organization's space.
            MvcResult first = mockMvc.perform(in(tenant, post(CHANNELS_PATH), owner, aChannelBody("")))
                    .andExpect(status().isCreated())
                    .andReturn();
            int firstPosition = Integer.parseInt(read(first, "$.data.position"));

            // Act and Assert: a second channel lands one place after it, behind every existing channel.
            mockMvc.perform(in(tenant, post(CHANNELS_PATH), owner, aChannelBody("")))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.position").value(firstPosition + 1));
            assertThat(firstPosition).isPositive();
        }
    }

    @Nested
    @DisplayName("Changing a channel")
    class UpdateChannel {

        @Test
        @DisplayName("An update without a visibility keeps the channel public")
        void withoutVisibility_keepsTheChannelPublic() throws Exception {
            // Arrange: a public channel.
            String channelId = aPublicChannel();

            // Act and Assert: the owner changes it without a visibility and it stays public.
            mockMvc.perform(in(tenant, put(CHANNELS_PATH + "/" + channelId), owner, aChannelBody("")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.visibility").value("PUBLIC"));
        }

        @Test
        @DisplayName("An update asking for a private channel is refused as a malformed body")
        void privateVisibility_isRefusedWith400() throws Exception {
            // Arrange: a public channel.
            String channelId = aPublicChannel();

            // Act and Assert: the owner asks for PRIVATE and gets 400.
            mockMvc.perform(in(tenant, put(CHANNELS_PATH + "/" + channelId), owner,
                            aChannelBody("\"visibility\":\"PRIVATE\",")))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("An update asking for a direct conversation is refused")
        void directVisibility_isRefusedWith422() throws Exception {
            // Arrange: a public channel.
            String channelId = aPublicChannel();

            // Act and Assert: the owner asks for DIRECT and gets 422 KAZ_VAL_065.
            mockMvc.perform(in(tenant, put(CHANNELS_PATH + "/" + channelId), owner,
                            aChannelBody("\"visibility\":\"DIRECT\",")))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value(DIRECT_NOT_ALLOWED));
        }
    }
}
