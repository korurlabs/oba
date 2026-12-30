package com.korur.oba.apps.skills.guardrail.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.skills.blob.entity.Blob;
import com.korur.oba.apps.skills.blob.service.BlobQueryService;
import com.korur.oba.apps.skills.guardrail.constant.GuardrailConstant;
import com.korur.oba.apps.skills.guardrail.constant.service.GuardrailServiceLogConstant;
import com.korur.oba.apps.skills.guardrail.dto.request.GuardrailQueryRequest;
import com.korur.oba.apps.skills.guardrail.dto.response.GuardrailDetailResponse;
import com.korur.oba.apps.skills.guardrail.dto.response.GuardrailListResponse;
import com.korur.oba.apps.skills.guardrail.dto.response.embedded.GuardrailPatternMapping;
import com.korur.oba.apps.skills.guardrail.entity.Guardrail;
import com.korur.oba.apps.skills.guardrail.mapper.GuardrailMapper;
import com.korur.oba.apps.skills.guardrail.repository.GuardrailRepository;
import com.korur.oba.apps.skills.guardrail.service.GuardrailQueryService;
import com.korur.oba.apps.skills.guardrail.specification.GuardrailSpecification;
import com.korur.oba.apps.skills.render.dto.internal.GuardrailSourceInternal;
import com.korur.oba.apps.skills.render.helper.GuardrailMappings;

/**
 * The {@link GuardrailQueryService} implementation.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GuardrailQueryServiceImpl implements GuardrailQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GuardrailQueryServiceImpl.class);

    // Version first, so the guardrails of one version stay together when a page lists several.
    private static final Sort LIST_SORT = Sort.by(GuardrailConstant.FIELD_VERSION_ID, GuardrailConstant.FIELD_NAME,
            GuardrailConstant.FIELD_ID);

    private final GuardrailRepository guardrailRepository;
    private final BlobQueryService blobQueryService;
    private final GuardrailMapper guardrailMapper;
    private final GuardrailMappings guardrailMappings;
    private final LoggingService loggingService;

    @Override
    public List<GuardrailListResponse> getGuardrails(UUID organizationId, GuardrailQueryRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, GuardrailServiceLogConstant.LISTING_GUARDRAILS, organizationId,
                request);
        List<Guardrail> guardrails = guardrailRepository.findAll(GuardrailSpecification.filterBy(organizationId, request),
                LIST_SORT);
        if (guardrails.isEmpty()) {
            return List.of();
        }
        Set<UUID> blobIds = new HashSet<>();
        // Collect each guardrail's blob, so the sizes are read in one query, not once per guardrail.
        for (Guardrail guardrail : guardrails) {
            blobIds.add(guardrail.getContentBlobId());
        }
        Map<UUID, Integer> sizes = blobQueryService.getSizesByIds(organizationId, blobIds);
        List<GuardrailListResponse> responses = new ArrayList<>();
        // Map each guardrail in list order with its path, the providers that run it and its size.
        for (Guardrail guardrail : guardrails) {
            responses.add(guardrailMapper.toListResponse(guardrail, pathOf(guardrail),
                    guardrailMappings.providersOf(sourceOf(guardrail)), sizes.get(guardrail.getContentBlobId())));
        }
        return responses;
    }

    @Override
    public GuardrailDetailResponse getGuardrail(UUID organizationId, UUID guardrailId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, GuardrailServiceLogConstant.READING_GUARDRAIL, guardrailId,
                organizationId);
        Guardrail guardrail = getEntityById(organizationId, guardrailId);
        Blob blob = blobQueryService.getEntityById(organizationId, guardrail.getContentBlobId());
        return guardrailMapper.toDetailResponse(guardrail, pathOf(guardrail), mappingsOf(guardrail), blob.getSize(),
                new String(blob.getContent(), StandardCharsets.UTF_8));
    }

    @Override
    public Guardrail getEntityById(UUID organizationId, UUID guardrailId) {
        // Looked up within the organization, so a guardrail of another organization answers the same
        // 404 as an unknown id.
        return guardrailRepository.findByIdAndOrganizationId(guardrailId, organizationId).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, GuardrailServiceLogConstant.GUARDRAIL_NOT_FOUND, guardrailId,
                    organizationId);
            return new NotFoundException(ExceptionDomainSkillsError.NOT_VERSIONED_RESOURCE_FOUND,
                    Map.of(GuardrailConstant.FIELD_GUARDRAIL_ID, guardrailId.toString()));
        });
    }

    @Override
    public List<Guardrail> getEntitiesByVersionId(UUID organizationId, UUID versionId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, GuardrailServiceLogConstant.LOADING_VERSION_GUARDRAILS, versionId);
        return guardrailRepository.findByOrganizationIdAndVersionIdOrderByNameAsc(organizationId, versionId);
    }

    private static String pathOf(Guardrail guardrail) {
        return guardrail.getName() + GuardrailConstant.FILE_SUFFIX;
    }

    // What each provider gets per pattern is derived from the stored fields on every read by the release
    // renderers, so it always agrees with what the current release code writes.
    private List<GuardrailPatternMapping> mappingsOf(Guardrail guardrail) {
        return guardrailMappings.of(sourceOf(guardrail));
    }

    // The stored guardrail in the shape the release renderers read, so the list and the detail ask them
    // about the same fields a release composes.
    private static GuardrailSourceInternal sourceOf(Guardrail guardrail) {
        return new GuardrailSourceInternal(GuardrailSourceInternal.pathOf(guardrail.getName()), guardrail.getType(),
                guardrail.getGuardType(), guardrail.getDecision(), List.copyOf(guardrail.getPatterns()), guardrail.getEvent(),
                guardrail.getMatcher(), guardrail.getScript());
    }
}
