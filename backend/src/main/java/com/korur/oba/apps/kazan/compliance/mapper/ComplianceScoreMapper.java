package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceScoreCalculation;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceScoreTrendPoint;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceScoreResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceScoreTrendPointResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScore;

/**
 * Maps the compliance score row and trend points to their response DTOs.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceScoreMapper {

    /**
     * Maps the score row to its response. Percentage and level come from the
     * row; the percentage per category is not stored, so it comes from a
     * calculation over the current controls, and the caller counts the scorable
     * controls.
     */
    @Mapping(target = "scorePercentage", source = "complianceScore.scorePercentage")
    @Mapping(target = "scoreLevel", source = "complianceScore.scoreLevel")
    @Mapping(target = "breakdownByCategory", source = "calculation.breakdownByCategory")
    @Mapping(target = "lastCalculatedAt", source = "complianceScore.lastCalculatedAt")
    ComplianceScoreResponse toResponse(ComplianceScore complianceScore, ComplianceScoreCalculation calculation, int scorableControlCount);

    /**
     * Maps one trend point to its response.
     */
    ComplianceScoreTrendPointResponse toTrendPointResponse(ComplianceScoreTrendPoint trendPoint);

    /**
     * Maps trend points to their responses, keeping their order.
     */
    List<ComplianceScoreTrendPointResponse> toTrendPointResponses(List<ComplianceScoreTrendPoint> trendPoints);
}
