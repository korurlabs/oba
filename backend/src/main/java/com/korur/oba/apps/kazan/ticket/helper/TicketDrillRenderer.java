package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.playbook.dto.embedded.PlaybookStep;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;

/**
 * Writes the playbook section of a new DRILL ticket's description in Markdown: the playbook's numbered steps,
 * the risks and controls the drill proves, and how the agent reports.
 *
 * The section is written once, when the ticket is created, so the agent's plan and build work from the text
 * people read and approve. Later edits of the playbook do not change a ticket that already exists.
 */
@Component
public class TicketDrillRenderer {

    // Indents the body of a numbered step, so Markdown keeps it inside the list item.
    private static final String STEP_INDENT = "   ";

    private static final String CODE_FENCE = "```";

    // A command that holds the usual fence itself needs a longer fence, or its block would end early.
    private static final String LONG_CODE_FENCE = "````";

    private static final String CLOSING_LINE = "During the build, perform every step, post the result of each step "
            + "and the grading per control as ticket comments, and finish the build without a pull request.";

    /**
     * Returns the description with the playbook section after it, separated by a blank line.
     *
     * @param description the description the person wrote, or null
     * @param playbook    the drill's playbook
     * @param risks       the risks the drill proves, in the order to list them
     * @param controls    the controls the drill proves, in the order to list them
     * @return the description with the playbook section
     */
    public String appendPlaybookSection(String description, Playbook playbook, List<ComplianceRisk> risks,
                                        List<ComplianceControl> controls) {
        StringBuilder text = new StringBuilder();
        // What the person wrote comes first, then the playbook's title.
        appendHeading(text, description, playbook);
        // The playbook's steps, one numbered item each.
        appendSteps(text, playbook.getSteps());
        // The risks and the controls the drill proves.
        appendRisks(text, risks);
        appendControls(text, controls);
        // How the agent reports what the drill showed.
        text.append(CLOSING_LINE);
        return text.toString();
    }

    /**
     * Writes the person's description, a blank line, and the section's heading with the playbook's key and title.
     */
    private static void appendHeading(StringBuilder text, String description, Playbook playbook) {
        if (description != null && !description.isBlank()) {
            text.append(description.stripTrailing()).append("\n\n");
        }
        text.append("## Playbook ").append(playbook.getKey()).append(": ").append(playbook.getTitle()).append("\n\n");
    }

    /**
     * Writes each step as a numbered item: its title, instructions, command in a fenced block and expected outcome.
     */
    private static void appendSteps(StringBuilder text, List<PlaybookStep> steps) {
        int number = 1;
        for (PlaybookStep step : steps) {
            text.append(number).append(". **").append(step.title()).append("**\n\n");
            // Every line is indented, so Markdown keeps it inside the numbered item.
            for (String line : step.instructions().split("\n", -1)) {
                text.append(STEP_INDENT).append(line).append("\n");
            }
            text.append("\n");
            // A step without a command gets no code block.
            if (step.command() != null) {
                String fence = CODE_FENCE;
                if (step.command().contains(CODE_FENCE)) {
                    fence = LONG_CODE_FENCE;
                }
                text.append(STEP_INDENT).append(fence).append("\n");
                for (String line : step.command().split("\n", -1)) {
                    text.append(STEP_INDENT).append(line).append("\n");
                }
                text.append(STEP_INDENT).append(fence).append("\n\n");
            }
            text.append(STEP_INDENT).append("Expected outcome: ").append(step.expectedOutcome()).append("\n\n");
            number = number + 1;
        }
    }

    /**
     * Writes the risks the drill proves, each with its key and title; nothing when there are none.
     */
    private static void appendRisks(StringBuilder text, List<ComplianceRisk> risks) {
        if (risks.isEmpty()) {
            return;
        }
        text.append("### Risks\n\n");
        for (ComplianceRisk risk : risks) {
            text.append("- ").append(risk.getKey()).append(": ").append(risk.getTitle()).append("\n");
        }
        text.append("\n");
    }

    /**
     * Writes the controls the drill proves, each with its key and name; nothing when there are none.
     */
    private static void appendControls(StringBuilder text, List<ComplianceControl> controls) {
        if (controls.isEmpty()) {
            return;
        }
        text.append("### Controls\n\n");
        for (ComplianceControl control : controls) {
            text.append("- ").append(control.getKey()).append(": ").append(control.getName()).append("\n");
        }
        text.append("\n");
    }
}
