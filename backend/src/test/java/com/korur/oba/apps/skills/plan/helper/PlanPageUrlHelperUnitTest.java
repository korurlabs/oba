package com.korur.oba.apps.skills.plan.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

// 3. Java SDK
import java.util.UUID;

/**
 * A plan's page link is the web app's origin followed by the plan page path, whether or not the configured origin
 * ends in a slash.
 */
class PlanPageUrlHelperUnitTest {

    @Nested
    @DisplayName("Building the link to a plan's page")
    class BuildPlanPageUrl {

        @Test
        @DisplayName("An origin without a trailing slash is followed by the plan page path")
        void originWithoutSlash_isFollowedByThePagePath() {
            // Arrange: a plan of a web app configured without a trailing slash.
            UUID planId = UUID.randomUUID();

            // Act: the plan's page link is built.
            String planUrl = PlanPageUrlHelper.buildPlanPageUrl("https://skills.example.com", planId);

            // Assert: the origin, the plan page path and the plan.
            assertEquals("https://skills.example.com/plans/" + planId, planUrl);
        }

        @Test
        @DisplayName("An origin with a trailing slash gives the same link, without a doubled slash")
        void originWithSlash_givesNoDoubledSlash() {
            // Arrange: a plan of a web app configured with a trailing slash.
            UUID planId = UUID.randomUUID();

            // Act: the plan's page link is built.
            String planUrl = PlanPageUrlHelper.buildPlanPageUrl("https://skills.example.com/", planId);

            // Assert: the same link as without the slash.
            assertEquals("https://skills.example.com/plans/" + planId, planUrl);
        }
    }
}
