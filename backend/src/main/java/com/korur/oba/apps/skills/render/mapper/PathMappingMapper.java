package com.korur.oba.apps.skills.render.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.render.dto.embedded.ProviderComparisonCell;
import com.korur.oba.apps.skills.render.dto.embedded.ProviderComparisonCount;
import com.korur.oba.apps.skills.render.dto.response.ProviderComparisonResponse;
import com.korur.oba.apps.skills.render.dto.response.ProviderDeliveryResponse;

/**
 * Maps a {@link ProviderComparisonCount}, a row of
 * {@link com.korur.oba.apps.skills.render.helper.ProviderComparisons} with its count, to the flat
 * {@link ProviderComparisonResponse} of the path mapping page, and each of its cells to a
 * {@link ProviderDeliveryResponse}.
 */
@Mapper(componentModel = "spring")
public interface PathMappingMapper {

    @Mapping(target = "source", source = "comparison.source")
    @Mapping(target = "kind", source = "comparison.kind")
    @Mapping(target = "providers", source = "comparison.providers")
    @Mapping(target = "count", source = "count")
    ProviderComparisonResponse toComparisonResponse(ProviderComparisonCount providerComparisonCount);

    List<ProviderComparisonResponse> toComparisonResponses(List<ProviderComparisonCount> providerComparisonCounts);

    ProviderDeliveryResponse toDeliveryResponse(ProviderComparisonCell providerComparisonCell);
}
