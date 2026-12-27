package com.korur.oba.apps.otak.fact.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.dto.request.FactCreateRequest;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.apps.otak.fact.entity.FactVersion;

/**
 * Purpose:
 * Maps a version of a fact from its request and to its response.
 *
 * Bigger picture:
 * Values are copied as they are, so a person approves exactly what was proposed. What the request may not decide,
 * such as the version number and the status, is left to the service.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Component
public class FactMapper {

    /**
     * Builds an unsaved version. The service sets its fact, version number, status and proposer.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public FactVersion toEntity(UUID organizationId, FactCreateRequest request) {
        return FactVersion.builder()
                .organizationId(organizationId)
                .text(request.text())
                .source(request.source())
                .endDate(request.endDate())
                .visibility(request.visibility())
                .ownerUserId(request.ownerUserId())
                .build();
    }

    /**
     * Maps a version to its response, with the key of its fact. Called inside a transaction, as the fact loads lazily.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public FactVersionResponse toVersionResponse(FactVersion version) {
        return FactVersionResponse.builder()
                .id(version.getId())
                .key(version.getFact().getKey())
                .versionNumber(version.getVersionNumber())
                .text(version.getText())
                .source(version.getSource())
                .endDate(version.getEndDate())
                .visibility(version.getVisibility())
                .status(version.getStatus())
                .createdAt(version.getCreatedAt())
                .build();
    }
}
