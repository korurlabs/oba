package com.korur.oba.apps.kalkan.page.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.core.exception.enums.ExceptionDomainKalkanError;
import com.korur.oba.apps.kalkan.page.constant.KalkanPageConstant;
import com.korur.oba.apps.kalkan.page.constant.service.KalkanPageServiceLogConstant;
import com.korur.oba.apps.kalkan.page.entity.KalkanPage;
import com.korur.oba.apps.kalkan.page.mapper.KalkanPageMapperHelper;
import com.korur.oba.apps.kalkan.page.repository.KalkanPageRepository;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Checks where a Kalkan page may live, so a move that would break the page tree is refused before
 * any row changes.
 */
@Component
@RequiredArgsConstructor
public class KalkanPageValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KalkanPageValidator.class);

    private final KalkanPageRepository kalkanPageRepository;
    private final KalkanPageMapperHelper kalkanPageMapperHelper;
    private final LoggingService loggingService;

    /**
     * Refuses to put a page and its subtree under the target when the target lies inside that
     * subtree (KLK_VAL_004 OWN_SUBTREE), when the tree would grow deeper than the limit
     * (KLK_VAL_004 TOO_DEEP), or when a sibling there has its slug (KLK_STA_001).
     */
    public void ensureFitsUnder(UUID organizationId, KalkanPage page, KalkanPage target) {
        // A page cannot move into its own subtree: the tree would become a loop.
        for (KalkanPage ancestor = target; ancestor != null; ancestor = ancestor.getParent()) {
            if (ancestor.getId().equals(page.getId())) {
                throw buildInvalidMove(organizationId, page, target, KalkanPageConstant.REASON_OWN_SUBTREE);
            }
        }
        // The deepest page of the moved subtree stays within the depth limit.
        int depth = kalkanPageMapperHelper.depthOf(target) + kalkanPageRepository.findSubtreeHeight(page.getId());
        if (depth > KalkanPageConstant.MAX_DEPTH) {
            throw buildInvalidMove(organizationId, page, target, KalkanPageConstant.REASON_TOO_DEEP);
        }
        // A path is built from slugs, so two siblings never share one.
        if (kalkanPageRepository.existsChildSlug(target.getId(), page.getSlug(), page.getId())) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, KalkanPageServiceLogConstant.SLUG_TAKEN,
                    page.getSlug(), target.getId(), organizationId);
            throw new ConflictException(ExceptionDomainKalkanError.STA_SLUG_TAKEN,
                    Map.of(KalkanPageConstant.FIELD_SLUG, page.getSlug()));
        }
    }

    private ValidationException buildInvalidMove(UUID organizationId, KalkanPage page, KalkanPage target, String reason) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, KalkanPageServiceLogConstant.MOVE_INVALID,
                page.getId(), target.getId(), organizationId, reason);
        Map<String, Object> errorValues = new HashMap<>();
        errorValues.put(KalkanPageConstant.FIELD_PAGE_ID, page.getId().toString());
        errorValues.put(KalkanPageConstant.FIELD_REASON, reason);
        // A depth refusal tells the client the limit it ran into.
        if (KalkanPageConstant.REASON_TOO_DEEP.equals(reason)) {
            errorValues.put(KalkanPageConstant.FIELD_MAX_DEPTH, KalkanPageConstant.MAX_DEPTH);
        }
        return new ValidationException(ExceptionDomainKalkanError.VAL_MOVE_INVALID, errorValues);
    }
}
