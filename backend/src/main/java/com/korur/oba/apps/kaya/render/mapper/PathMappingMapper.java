package com.korur.oba.apps.kaya.render.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kaya.render.dto.embedded.ToolComparisonCell;
import com.korur.oba.apps.kaya.render.dto.embedded.ToolComparisonCount;
import com.korur.oba.apps.kaya.render.dto.response.ToolComparisonResponse;
import com.korur.oba.apps.kaya.render.dto.response.ToolDeliveryResponse;

/**
 * Maps a {@link ToolComparisonCount}, a row of
 * {@link com.korur.oba.apps.kaya.render.helper.ToolComparisons} with its count, to the flat
 * {@link ToolComparisonResponse} of the path mapping page, and each of its cells to a
 * {@link ToolDeliveryResponse}.
 */
@Mapper(componentModel = "spring")
public interface PathMappingMapper {

    @Mapping(target = "source", source = "comparison.source")
    @Mapping(target = "kind", source = "comparison.kind")
    @Mapping(target = "tools", source = "comparison.tools")
    @Mapping(target = "count", source = "count")
    ToolComparisonResponse toComparisonResponse(ToolComparisonCount toolComparisonCount);

    List<ToolComparisonResponse> toComparisonResponses(List<ToolComparisonCount> toolComparisonCounts);

    ToolDeliveryResponse toDeliveryResponse(ToolComparisonCell toolComparisonCell);
}
