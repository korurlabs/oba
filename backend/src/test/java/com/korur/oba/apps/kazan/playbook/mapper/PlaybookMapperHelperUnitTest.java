package com.korur.oba.apps.kazan.playbook.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;

/**
 * Purpose:
 * Pins how the checked runbooks of a request land on a playbook's set: a create adds them all, an update keeps the
 * runbooks that stay, removes the ones that left and adds the new ones.
 *
 * Bigger picture:
 * The set is a plain join table, so keeping the stored instance of a runbook that stays means Hibernate writes no
 * join row for it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@DisplayName("Putting runbooks on a playbook")
class PlaybookMapperHelperUnitTest {

    // The helper under test.
    private final PlaybookMapperHelper helper = new PlaybookMapperHelper();

    private static Runbook runbook(UUID runbookId) {
        return Runbook.builder().id(runbookId).build();
    }

    @Nested
    @DisplayName("Adding the runbooks of a new playbook")
    class SetCreateRelations {

        @Test
        @DisplayName("Every checked runbook joins the set")
        void runbooks_allJoinTheSet() {
            // Arrange: two checked runbooks and a new playbook.
            Runbook first = runbook(UUID.randomUUID());
            Runbook second = runbook(UUID.randomUUID());
            Playbook playbook = Playbook.builder().build();

            // Act: the runbooks are put on the new playbook.
            helper.setCreateRelations(playbook, List.of(first, second));

            // Assert: both are in the set.
            assertThat(playbook.getRunbooks()).containsExactlyInAnyOrder(first, second);
        }
    }

    @Nested
    @DisplayName("Changing the runbooks of a stored playbook")
    class SetUpdateRelations {

        @Test
        @DisplayName("A runbook that stays keeps its stored instance, one that left is removed, a new one is added")
        void stayingRunbook_keepsItsInstance() {
            // Arrange: a playbook holds A and B; the update names B (another instance) and C.
            UUID runbookB = UUID.randomUUID();
            Runbook storedA = runbook(UUID.randomUUID());
            Runbook storedB = runbook(runbookB);
            Runbook requestedB = runbook(runbookB);
            Runbook requestedC = runbook(UUID.randomUUID());
            Playbook playbook = Playbook.builder().build();
            playbook.getRunbooks().add(storedA);
            playbook.getRunbooks().add(storedB);

            // Act: the set is changed.
            helper.setUpdateRelations(playbook, List.of(requestedB, requestedC));

            // Assert: B kept its stored instance, C joined, A is gone.
            assertThat(playbook.getRunbooks()).containsExactlyInAnyOrder(storedB, requestedC);
        }
    }

    @Nested
    @DisplayName("Replacing the controls of a playbook")
    class SetControls {

        /**
         * The links become exactly the checked controls; earlier links are dropped.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("The controls are replaced as a whole")
        void controls_areReplacedAsAWhole() {
            // Arrange: the playbook links an old control.
            Playbook playbook = Playbook.builder().build();
            playbook.getControls().add(ComplianceControl.builder().id(UUID.randomUUID()).build());
            ComplianceControl newControl = ComplianceControl.builder().id(UUID.randomUUID()).build();

            // Act: the controls are replaced.
            helper.setControls(playbook, List.of(newControl));

            // Assert: only the new control is linked.
            assertThat(playbook.getControls()).containsExactly(newControl);
        }
    }
}
