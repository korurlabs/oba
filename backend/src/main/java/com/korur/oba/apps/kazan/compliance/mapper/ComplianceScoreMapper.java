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
 * Purpose:
 * Maps the stored {@link ComplianceScore} row and the {@link ComplianceScoreTrendPoint}s
 * to their response DTOs, {@link ComplianceScoreResponse} and
 * {@link ComplianceScoreTrendPointResponse}.
 *
 * Bigger picture:
 * Shapes the compliance score and its daily trend for the Compliance Score page. Used
 * by {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceScoreQueryServiceImpl}; the mapper only shapes
 * data, the score itself is computed by the scoring services.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceScoreMapper {

    /**
     * Purpose:
     * Maps the score row to its {@link ComplianceScoreResponse}.
     *
     * Bigger picture:
     * Percentage and level come from the {@link ComplianceScore} row; the percentage
     * per category is not stored, so it comes from a {@link ComplianceScoreCalculation}
     * over the current controls, and the caller counts the scorable controls.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param complianceScore the stored score row of the organization
     * @param calculation the calculation over the current controls, for the breakdown per category
     * @param scorableControlCount how many controls count towards the score
     * @return the score response
     */
    @Mapping(target = "scorePercentage", source = "complianceScore.scorePercentage")
    @Mapping(target = "scoreLevel", source = "complianceScore.scoreLevel")
    @Mapping(target = "breakdownByCategory", source = "calculation.breakdownByCategory")
    @Mapping(target = "lastCalculatedAt", source = "complianceScore.lastCalculatedAt")
    ComplianceScoreResponse toResponse(ComplianceScore complianceScore, ComplianceScoreCalculation calculation, int scorableControlCount);

    /**
     * Purpose:
     * Maps one {@link ComplianceScoreTrendPoint} to its {@link ComplianceScoreTrendPointResponse}.
     *
     * Bigger picture:
     * One point is one day of the trend chart on the Compliance Score page.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param trendPoint the trend point
     * @return the response
     */
    ComplianceScoreTrendPointResponse toTrendPointResponse(ComplianceScoreTrendPoint trendPoint);

    /**
     * Purpose:
     * Maps trend points to their responses, keeping their order.
     *
     * Bigger picture:
     * The points arrive oldest first, the order the trend chart draws them in.
     * MapStruct calls {@link #toTrendPointResponse} for each one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param trendPoints the trend points, oldest first
     * @return the responses, in the same order
     */
    List<ComplianceScoreTrendPointResponse> toTrendPointResponses(List<ComplianceScoreTrendPoint> trendPoints);
}
