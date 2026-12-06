package com.korur.oba.apps.kaya.guardrail.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kaya.guardrail.dto.response.GuardrailDetailResponse;
import com.korur.oba.apps.kaya.guardrail.dto.response.GuardrailListResponse;
import com.korur.oba.apps.kaya.guardrail.dto.response.embedded.GuardrailToolEffect;
import com.korur.oba.apps.kaya.guardrail.entity.Guardrail;

/**
 * Maps {@link Guardrail}s with their path, {@link GuardrailToolEffect}s, size and content to
 * {@link GuardrailListResponse}s and {@link GuardrailDetailResponse}s.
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
    @Mapping(target = "decision", source = "guardrail.decision")
    @Mapping(target = "patterns", source = "guardrail.patterns")
    @Mapping(target = "event", source = "guardrail.event")
    @Mapping(target = "matcher", source = "guardrail.matcher")
    @Mapping(target = "script", source = "guardrail.script")
    @Mapping(target = "tools", source = "tools")
    @Mapping(target = "sizeBytes", source = "sizeBytes")
    GuardrailListResponse toListResponse(Guardrail guardrail, String path, List<GuardrailToolEffect> tools,
            Integer sizeBytes);

    @Mapping(target = "id", source = "guardrail.id")
    @Mapping(target = "versionId", source = "guardrail.versionId")
    @Mapping(target = "path", source = "path")
    @Mapping(target = "name", source = "guardrail.name")
    @Mapping(target = "category", source = "guardrail.category")
    @Mapping(target = "description", source = "guardrail.description")
    @Mapping(target = "type", source = "guardrail.type")
    @Mapping(target = "decision", source = "guardrail.decision")
    @Mapping(target = "patterns", source = "guardrail.patterns")
    @Mapping(target = "event", source = "guardrail.event")
    @Mapping(target = "matcher", source = "guardrail.matcher")
    @Mapping(target = "script", source = "guardrail.script")
    @Mapping(target = "tools", source = "tools")
    @Mapping(target = "sizeBytes", source = "sizeBytes")
    @Mapping(target = "content", source = "content")
    @Mapping(target = "createdAt", source = "guardrail.createdAt")
    @Mapping(target = "updatedAt", source = "guardrail.updatedAt")
    GuardrailDetailResponse toDetailResponse(Guardrail guardrail, String path, List<GuardrailToolEffect> tools,
            Integer sizeBytes, String content);
}
