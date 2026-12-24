package com.korur.oba.connect.cloudflare.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.dto.response.CloudflareConnectionResponse;
import com.korur.oba.connect.cloudflare.entity.CloudflareConnection;
import com.korur.oba.connect.cloudflare.fixture.CloudflareConnectionTestData;

/**
 * Purpose:
 * The Cloudflare connection mapper copies every field of the entity into the response.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@DisplayName("Mapping a Cloudflare connection")
class CloudflareConnectionMapperUnitTest {

    private final CloudflareConnectionMapper mapper = new CloudflareConnectionMapper();
    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();
    private final Instant createdAt = Instant.parse("2026-12-01T09:00:00Z");
    private final Instant updatedAt = Instant.parse("2026-12-20T15:30:00Z");

    @Nested
    @DisplayName("toResponse")
    class ToResponse {

        @Test
        @DisplayName("Every field of the connection reaches the response")
        void storedConnection_mapsEveryField() {
            // Arrange: a stored connection with two different times, so a swapped or dropped time fails.
            CloudflareConnection connection = CloudflareConnection.builder()
                    .id(connectionId)
                    .teamDomain(CloudflareConnectionTestData.TEAM_DOMAIN)
                    .audTag(CloudflareConnectionTestData.AUD_TAG)
                    .version(3L)
                    .organizationId(organizationId)
                    .createdAt(createdAt)
                    .updatedAt(updatedAt)
                    .build();

            // Act: map it.
            CloudflareConnectionResponse response = mapper.toResponse(connection);

            // Assert: id, values, version and times are copied.
            assertThat(response.id()).isEqualTo(connectionId);
            assertThat(response.teamDomain()).isEqualTo(CloudflareConnectionTestData.TEAM_DOMAIN);
            assertThat(response.audTag()).isEqualTo(CloudflareConnectionTestData.AUD_TAG);
            assertThat(response.version()).isEqualTo(3L);
            assertThat(response.createdAt()).isEqualTo(createdAt);
            assertThat(response.updatedAt()).isEqualTo(updatedAt);
        }
    }
}
