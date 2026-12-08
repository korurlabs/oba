package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.playbook.dto.embedded.PlaybookStep;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;

class TicketDrillRendererUnitTest {

    private final TicketDrillRenderer renderer = new TicketDrillRenderer();

    private static Playbook playbook(List<PlaybookStep> steps) {
        return Playbook.builder().key("KPBK-03").title("Restore the database").steps(new ArrayList<>(steps)).build();
    }

    @Nested
    @DisplayName("Adding the playbook section to a new DRILL ticket's description")
    class AppendPlaybookSection {

        @Test
        @DisplayName("The section follows the person's text and lists the steps, risks, controls and closing line")
        void fullPlaybook_writesEverySection() {
            // Arrange: a playbook of two steps, one with a command, one risk and one control.
            Playbook playbook = playbook(List.of(
                    new PlaybookStep("Take a backup", "Run the backup job.", "pg_dump oba > oba.sql",
                            "The dump file exists."),
                    new PlaybookStep("Check the restore", "Compare the row counts.\nNote any difference.", null,
                            "The counts match.")));
            ComplianceRisk risk = ComplianceRisk.builder().key("KRSK-02").title("Data loss").build();
            ComplianceControl control = ComplianceControl.builder().key("KCTL-05").name("Daily backups").build();

            // Act
            String result = renderer.appendPlaybookSection("Quarterly drill.\n", playbook, List.of(risk),
                    List.of(control));

            // Assert: the person's text comes first, then each part in order.
            assertThat(result).startsWith("Quarterly drill.\n\n## Playbook KPBK-03: Restore the database\n\n");
            assertThat(result).contains("1. **Take a backup**\n\n   Run the backup job.\n\n"
                    + "   ```\n   pg_dump oba > oba.sql\n   ```\n\n   Expected outcome: The dump file exists.\n\n");
            assertThat(result).contains("2. **Check the restore**\n\n   Compare the row counts.\n"
                    + "   Note any difference.\n\n   Expected outcome: The counts match.\n\n");
            assertThat(result).contains("### Risks\n\n- KRSK-02: Data loss\n\n");
            assertThat(result).contains("### Controls\n\n- KCTL-05: Daily backups\n\n");
            assertThat(result).endsWith("finish the build without a pull request.");
        }

        @Test
        @DisplayName("Without a description, without risks and without controls only the playbook is written")
        void noDescriptionNoLinks_writesOnlyThePlaybook() {
            // Arrange
            Playbook playbook = playbook(List.of(new PlaybookStep("Kill a pod", "Delete one pod.", null,
                    "A new pod starts.")));

            // Act
            String result = renderer.appendPlaybookSection(null, playbook, List.of(), List.of());

            // Assert
            assertThat(result).startsWith("## Playbook KPBK-03: Restore the database\n\n1. **Kill a pod**");
            assertThat(result).doesNotContain("### Risks").doesNotContain("### Controls");
        }

        @Test
        @DisplayName("A command that holds a code fence is fenced with a longer fence, so its block stays whole")
        void commandWithFence_usesLongerFence() {
            // Arrange
            Playbook playbook = playbook(List.of(new PlaybookStep("Print", "Print a fence.", "echo '```'",
                    "The fence prints.")));

            // Act
            String result = renderer.appendPlaybookSection("", playbook, List.of(), List.of());

            // Assert
            assertThat(result).contains("   ````\n   echo '```'\n   ````\n");
        }
    }
}
