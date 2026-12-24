package com.korur.oba.connect.cloudflare.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.cloudflare.dto.response.CloudflareConnectionResponse;
import com.korur.oba.connect.cloudflare.entity.CloudflareConnection;

/**
 * Purpose:
 * Builds the responses of an organization's Cloudflare connection.
 *
 * Bigger picture:
 * The connection holds only public values, so every field is copied as it is. Called only inside a
 * transaction of the Cloudflare connection services.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
public class CloudflareConnectionMapper {

    /**
     * Purpose:
     * Maps one connection to its response.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param connection the connection
     * @return the response
     */
    public CloudflareConnectionResponse toResponse(CloudflareConnection connection) {
        return CloudflareConnectionResponse.builder()
                .id(connection.getId())
                .teamDomain(connection.getTeamDomain())
                .audTag(connection.getAudTag())
                .version(connection.getVersion())
                .createdAt(connection.getCreatedAt())
                .updatedAt(connection.getUpdatedAt())
                .build();
    }
}
