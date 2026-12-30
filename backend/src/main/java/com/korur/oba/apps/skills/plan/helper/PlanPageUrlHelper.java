package com.korur.oba.apps.skills.plan.helper;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.plan.constant.PlanConstant;

/**
 * Purpose:
 * Builds the link to a plan's page in the Skills web app, where people review the plan.
 *
 * Bigger picture:
 * A session's CLI shows this link with the verdict on its plan and with the feedback it hands to the session, and
 * an agent run links its plan the same way, so every link to a plan page is built here once. The web app's origin
 * comes from {@link com.korur.oba.apps.skills.delivery.DeliveryProposalProperties#webUrl()}, which may be configured
 * with or without a trailing slash.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class PlanPageUrlHelper {

    private PlanPageUrlHelper() {
    }

    /**
     * Purpose:
     * Builds the link to the page of one plan under the web app's origin.
     *
     * Bigger picture:
     * The plan mapper calls it for the verdict a session waits for and for each feedback item a session receives,
     * and {@link com.korur.oba.apps.skills.plan.service.PlanQueryService#getPlanPageUrl} calls it for the agent run
     * that links its plan. A configured origin that ends in a slash yields the same link as one without it.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param webUrl the web app's origin as configured, with or without a trailing slash
     * @param planId the plan
     * @return the link to the plan's page
     */
    public static String buildPlanPageUrl(String webUrl, UUID planId) {
        // The web app's origin without a trailing slash, so the page path joins it once
        String webOrigin = selectWebOrigin(webUrl);

        // The plan's page under that origin
        return webOrigin + PlanConstant.PLAN_PAGE_PATH + planId;
    }

    private static String selectWebOrigin(String webUrl) {
        // A configured origin that ends in a slash loses it, since the page path brings its own
        if (webUrl.endsWith(PlanConstant.URL_PATH_SEPARATOR)) {
            return webUrl.substring(0, webUrl.length() - PlanConstant.URL_PATH_SEPARATOR.length());
        }
        return webUrl;
    }
}
