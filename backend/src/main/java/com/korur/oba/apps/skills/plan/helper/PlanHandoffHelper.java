package com.korur.oba.apps.skills.plan.helper;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.apps.skills.plan.constant.PlanConstant;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.session.dto.response.SessionHandoffResponse;
import com.korur.oba.dojo.util.NumberUtil;

/**
 * Purpose:
 * Reads from the handoffs of a plan's feature what the plan page shows about them: the unit of the spec each
 * handoff implements, and the planning handoff that still names the spec.
 *
 * Bigger picture:
 * A handoff is a markdown file a session captured, so these values are worked out from its text. The plan
 * mapper calls this helper while it builds the plan detail, and a handoff's text never leaves the plan domain
 * in any other shape.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class PlanHandoffHelper {

    private static final Pattern UNIT_NUMBER = Pattern.compile(PlanConstant.UNIT_NUMBER_PATTERN);
    private static final String WINDOWS_LINE_END = "\r\n";
    private static final String LINE_END = "\n";

    private PlanHandoffHelper() {
    }

    /**
     * Purpose:
     * Picks the unit of the spec a handoff implements: the first "unit N" of its "Scope given" section.
     *
     * Bigger picture:
     * The plan page lists the handoffs of a spec's feature by unit, so a reader sees which unit each session
     * worked on. A handoff whose scope names no unit, or names it outside that section, shows none.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param handoff the handoff as a session captured it
     * @return the unit number; null when the "Scope given" section names none
     */
    public static Integer selectUnitNumber(SessionHandoffResponse handoff) {
        boolean inScope = false;
        // Read the handoff line by line, with Windows line ends read as plain ones
        for (String line : handoff.content().replace(WINDOWS_LINE_END, LINE_END).split(LINE_END, -1)) {
            // A heading ends the section before it and may open the "Scope given" section
            if (line.startsWith(PlanConstant.SECTION_PREFIX)) {
                // The heading after "Scope given" ends it without a unit
                if (inScope) {
                    return null;
                }
                inScope = line.strip().equals(PlanConstant.SCOPE_GIVEN_HEADING);
                continue;
            }
            // Within "Scope given" the first "unit N" names the unit
            if (inScope) {
                Matcher unit = UNIT_NUMBER.matcher(line);
                if (unit.find()) {
                    return NumberUtil.parseInt(unit.group(1)).orElse(null);
                }
            }
        }
        return null;
    }

    /**
     * Purpose:
     * Picks the planning handoff of a spec's feature, while it still names the spec's path.
     *
     * Bigger picture:
     * The feature of a spec was linked from its planning handoff, but a newer capture of that handoff may have
     * dropped the spec, and then the plan page no longer links to it. Only a spec has a planning handoff.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param plan     the plan whose page is shown
     * @param handoffs the newest handoffs of the plan's feature that the reader may see
     * @return the planning handoff's path; null for a plan of another kind or without a feature, and when no
     *         planning handoff names the spec
     */
    public static String selectPlanningHandoffPath(Plan plan, List<SessionHandoffResponse> handoffs) {
        // Only a spec with a feature has a planning handoff
        if (plan.getKind() != PlanKind.SPEC || plan.getFeature() == null) {
            return null;
        }
        String planningPath = plan.getFeature() + PlanConstant.HANDOFF_PATH_SEPARATOR
                + PlanConstant.PLANNING_HANDOFF_FILE;
        // The first handoff at the planning path that still names the spec
        for (SessionHandoffResponse handoff : handoffs) {
            if (handoff.path().equals(planningPath) && handoff.content().contains(plan.getPath())) {
                return handoff.path();
            }
        }
        return null;
    }
}
