package com.korur.oba.apps.skills.guardrail.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.guardrail.dto.response.GuardrailDetailResponse;
import com.korur.oba.apps.skills.guardrail.dto.response.GuardrailListResponse;
import com.korur.oba.apps.skills.guardrail.dto.response.embedded.GuardrailPatternMapping;
import com.korur.oba.apps.skills.guardrail.entity.Guardrail;
import com.korur.oba.apps.skills.render.enums.AgentProvider;

/**
 * Maps {@link Guardrail}s with their path, {@link AgentProvider}s and size to {@link GuardrailListResponse}s, and with their path,
 * {@link GuardrailPatternMapping}s, size and content to {@link GuardrailDetailResponse}s.
 */
@Mapper(componentModel = "spring")
public interface GuardrailMapper {

    @Mapping(target = "id", source = "guardrail.id")
    @Mapping(target = "versionId", source = "guardrail.versionId")
    @Mapping(target = "path", source = "path")
    @Mapping(target = "name", source = "guardrail.name")
    @Mapping(target = "category", source = "guardrail.category")
    @Mapping(target = "description", source = "guardrail.description")
    @Mapping(target = "type", source = "guardrail.type")
    @Mapping(target = "guardType", source = "guardrail.guardType")
    @Mapping(target = "decision", source = "guardrail.decision")
    @Mapping(target = "patterns", source = "guardrail.patterns")
    @Mapping(target = "event", source = "guardrail.event")
    @Mapping(target = "matcher", source = "guardrail.matcher")
    @Mapping(target = "script", source = "guardrail.script")
    @Mapping(target = "providers", source = "providers")
    @Mapping(target = "sizeBytes", source = "sizeBytes")
    GuardrailListResponse toListResponse(Guardrail guardrail, String path, List<AgentProvider> providers, Integer sizeBytes);

    @Mapping(target = "id", source = "guardrail.id")
    @Mapping(target = "versionId", source = "guardrail.versionId")
    @Mapping(target = "path", source = "path")
    @Mapping(target = "name", source = "guardrail.name")
    @Mapping(target = "category", source = "guardrail.category")
    @Mapping(target = "description", source = "guardrail.description")
    @Mapping(target = "type", source = "guardrail.type")
    @Mapping(target = "guardType", source = "guardrail.guardType")
    @Mapping(target = "decision", source = "guardrail.decision")
    @Mapping(target = "patterns", source = "guardrail.patterns")
    @Mapping(target = "event", source = "guardrail.event")
    @Mapping(target = "matcher", source = "guardrail.matcher")
    @Mapping(target = "script", source = "guardrail.script")
    @Mapping(target = "mappings", source = "mappings")
    @Mapping(target = "sizeBytes", source = "sizeBytes")
    @Mapping(target = "content", source = "content")
    @Mapping(target = "createdAt", source = "guardrail.createdAt")
    @Mapping(target = "updatedAt", source = "guardrail.updatedAt")
    GuardrailDetailResponse toDetailResponse(Guardrail guardrail, String path, List<GuardrailPatternMapping> mappings,
            Integer sizeBytes, String content);
}
