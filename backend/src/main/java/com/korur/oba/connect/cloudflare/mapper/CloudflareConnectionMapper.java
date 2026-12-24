package com.korur.oba.connect.cloudflare.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.constant.CloudflareConnectionConstant;
import com.korur.oba.connect.cloudflare.dto.CloudflarePosturePrincipal;
import com.korur.oba.connect.cloudflare.dto.request.CloudflareConnectionCreateRequest;
import com.korur.oba.connect.cloudflare.dto.request.CloudflareConnectionUpdateRequest;
import com.korur.oba.connect.cloudflare.dto.response.CloudflareConnectionResponse;
import com.korur.oba.connect.cloudflare.entity.CloudflareConnection;

/**
 * Purpose:
 * Maps an organization's Cloudflare connection between its requests, its entity, its response and its
 * audit values, and to the caller of the posture API.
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

    /**
     * Purpose:
     * Maps the connection an Access token was signed for to the caller of the posture API.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param connection the connection whose team domain and AUD tag the token matched
     * @return the caller, with the connection's organization
     */
    public CloudflarePosturePrincipal toPosturePrincipal(CloudflareConnection connection) {
        return new CloudflarePosturePrincipal(connection.getId(), connection.getOrganizationId(),
                connection.getTeamDomain(), connection.getAudTag());
    }

    /**
     * Purpose:
     * Builds a new connection of the organization from the admin's values.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization of the request, which owns the connection
     * @param request        the Access application's team domain and AUD tag
     * @return the unsaved connection
     */
    public CloudflareConnection toEntity(UUID organizationId, CloudflareConnectionCreateRequest request) {
        return CloudflareConnection.builder()
                .teamDomain(request.teamDomain())
                .audTag(request.audTag())
                .organizationId(organizationId)
                .build();
    }

    /**
     * Purpose:
     * Applies a full update to the connection: both values are replaced.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param connection the connection to change
     * @param request    the new team domain and AUD tag
     */
    public void updateEntity(CloudflareConnection connection, CloudflareConnectionUpdateRequest request) {
        connection.setTeamDomain(request.teamDomain());
        connection.setAudTag(request.audTag());
    }

    /**
     * Purpose:
     * Describes a connection for an audit row: the team domain and the AUD tag it trusts.
     *
     * Bigger picture:
     * A change of the trusted Access application decides which Cloudflare account may read the posture of
     * the organization's Macs, so the trail keeps both values before and after.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param connection the connection
     * @return the audit values
     */
    public Map<String, Object> toAuditValues(CloudflareConnection connection) {
        Map<String, Object> auditValues = new LinkedHashMap<>();
        auditValues.put(CloudflareConnectionConstant.AUDIT_FIELD_TEAM_DOMAIN, connection.getTeamDomain());
        auditValues.put(CloudflareConnectionConstant.AUDIT_FIELD_AUD_TAG, connection.getAudTag());
        return auditValues;
    }
}
