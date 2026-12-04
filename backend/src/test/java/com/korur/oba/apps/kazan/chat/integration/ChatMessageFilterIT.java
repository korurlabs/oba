package com.korur.oba.apps.kazan.chat.integration;

// 1. Framework-level
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

// 4. Internal
import com.korur.oba.apps.kaya.support.AbstractTenantIT;

/**
 * The limits of a channel page's filters against the whole request chain: the pull requests
 * channel's reviewer filter takes at most 50 reviewers, so a filter longer than that is refused
 * before any query runs.
 */
class ChatMessageFilterIT extends AbstractTenantIT {

    private Tenant tenant;
    private RequestPostProcessor member;
    private String channelId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        member = jwtOf(tenant.member().getUser());
        RequestPostProcessor owner = jwtOf(tenant.owner().getUser());
        channelId = read(mockMvc.perform(in(tenant, post("/kazan/chat/channels"), owner,
                        "{\"name\":\"filters\",\"visibility\":\"PUBLIC\",\"purpose\":\"GENERAL\"}"))
                .andExpect(status().is2xxSuccessful())
                .andReturn(), "$.data.id");
    }

    @Test
    void reviewerFilter_takesFiftyReviewersAndRefusesTheFiftyFirst() throws Exception {
        // Act & Assert
        mockMvc.perform(in(tenant, get("/kazan/chat/messages")
                        .param("channelId", channelId)
                        .param("reviewerIds", reviewers(50)), member, null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/kazan/chat/messages")
                        .param("channelId", channelId)
                        .param("reviewerIds", reviewers(51)), member, null))
                .andExpect(status().isUnprocessableEntity());
    }

    private static String reviewers(int count) {
        return Stream.generate(UUID::randomUUID).limit(count).map(UUID::toString).collect(Collectors.joining(","));
    }
}
