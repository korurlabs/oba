package com.korur.oba.apps.otak.fact.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.dto.request.FactCreateRequest;
import com.korur.oba.apps.otak.fact.dto.response.FactListResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactPublicVersionResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;

/**
 * Purpose:
 * Maps a version of a fact from its request, to its full response and to its response for public content, and a fact
 * with its versions to one response.
 *
 * Bigger picture:
 * Values are copied as they are, so a person approves exactly what was proposed. What the request may not decide,
 * such as the version number and the status, is left to the service. The response for public content leaves the source
 * out, as the source of a public fact can still be internal.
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

    /**
     * Maps a version to its response for public content, with the key of its fact. The source is left out, as it can be
     * internal. Called inside a transaction, as the fact loads lazily.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public FactPublicVersionResponse toPublicVersionResponse(FactVersion version) {
        return FactPublicVersionResponse.builder()
                .id(version.getId())
                .key(version.getFact().getKey())
                .versionNumber(version.getVersionNumber())
                .text(version.getText())
                .endDate(version.getEndDate())
                .visibility(version.getVisibility())
                .status(version.getStatus())
                .createdAt(version.getCreatedAt())
                .build();
    }

    /**
     * Maps a fact to its response with the given versions, in the order they are given. The versions are an argument,
     * as {@link Fact} does not hold them. Called inside a transaction, as each version reads the key of its fact.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public FactListResponse toListResponse(Fact fact, List<FactVersion> versions) {
        // Every version of the fact, in the order the reader sees them
        List<FactVersionResponse> versionResponses = buildVersionResponses(versions);

        // The fact with its history
        return FactListResponse.builder()
                .id(fact.getId())
                .key(fact.getKey())
                .versions(versionResponses)
                .build();
    }

    private List<FactVersionResponse> buildVersionResponses(List<FactVersion> versions) {
        List<FactVersionResponse> versionResponses = new ArrayList<>();
        for (FactVersion version : versions) {
            versionResponses.add(toVersionResponse(version));
        }
        return versionResponses;
    }
}
