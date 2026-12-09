package com.korur.oba.apps.kazan.playbook.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookCreateRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookRunbookRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookUpdateRequest;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.entity.PlaybookRunbook;

/**
 * Purpose:
 * Pins how the entries of a request land on a playbook: in request order with stripped conditions, each pointing
 * back at its playbook, and on an update a runbook that stays keeps its stored row.
 *
 * Bigger picture:
 * The database allows each runbook once per playbook and checks it at once, while new rows are written before old
 * ones are deleted; reusing the row of a runbook that stays is what lets an update keep or reorder a runbook.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@DisplayName("Putting playbook entries on a playbook")
class PlaybookMapperHelperUnitTest {

    // The helper under test, over the generated mapper.
    private final PlaybookMapperHelper helper = new PlaybookMapperHelper(new PlaybookMapperImpl());

    private static PlaybookRunbook storedEntry(Playbook playbook, UUID runbookId, int position, String condition) {
        PlaybookRunbook entry = PlaybookRunbook.builder().id(UUID.randomUUID()).runbookId(runbookId)
                .position(position).condition(condition).playbook(playbook).build();
        playbook.getRunbooks().add(entry);
        return entry;
    }

    @Nested
    @DisplayName("Adding the entries of a new playbook")
    class SetCreateRelations {

        @Test
        @DisplayName("The entries join in request order at positions 0 to n-1 with stripped conditions")
        void entries_joinInRequestOrder() {
            // Arrange: a create request with two entries.
            UUID firstRunbookId = UUID.randomUUID();
            UUID secondRunbookId = UUID.randomUUID();
            PlaybookCreateRequest request = new PlaybookCreateRequest("Outage", null, List.of(
                    new PlaybookRunbookRequest(firstRunbookId, "  If the database is down  "),
                    new PlaybookRunbookRequest(secondRunbookId, "Always")));
            Playbook playbook = Playbook.builder().build();

            // Act: the entries are put on the new playbook.
            helper.setCreateRelations(request, playbook);

            // Assert: both joined in order, pointing back at the playbook.
            assertThat(playbook.getRunbooks())
                    .extracting(PlaybookRunbook::getRunbookId, PlaybookRunbook::getPosition,
                            PlaybookRunbook::getCondition, PlaybookRunbook::getPlaybook)
                    .containsExactly(tuple(firstRunbookId, 0, "If the database is down", playbook),
                            tuple(secondRunbookId, 1, "Always", playbook));
        }
    }

    @Nested
    @DisplayName("Replacing the entries of a stored playbook")
    class SetUpdateRelations {

        @Test
        @DisplayName("A runbook that stays keeps its row with the new place and condition, one that left is dropped")
        void stayingRunbook_keepsItsRow() {
            // Arrange: a playbook runs runbooks A and B; the update moves B first, drops A and adds C.
            Playbook playbook = Playbook.builder().build();
            UUID runbookA = UUID.randomUUID();
            UUID runbookB = UUID.randomUUID();
            UUID runbookC = UUID.randomUUID();
            storedEntry(playbook, runbookA, 0, "Old A");
            PlaybookRunbook storedB = storedEntry(playbook, runbookB, 1, "Old B");
            PlaybookUpdateRequest request = new PlaybookUpdateRequest("Outage", null, List.of(
                    new PlaybookRunbookRequest(runbookB, " New B "),
                    new PlaybookRunbookRequest(runbookC, "New C")), 0);

            // Act: the entries are replaced.
            helper.setUpdateRelations(request, playbook);

            // Assert: B kept its row at position 0, C joined at 1, A is gone.
            assertThat(playbook.getRunbooks())
                    .extracting(PlaybookRunbook::getRunbookId, PlaybookRunbook::getPosition,
                            PlaybookRunbook::getCondition)
                    .containsExactly(tuple(runbookB, 0, "New B"), tuple(runbookC, 1, "New C"));
            assertThat(playbook.getRunbooks().get(0)).isSameAs(storedB);
            assertThat(playbook.getRunbooks().get(1).getId()).isNull();
            assertThat(playbook.getRunbooks().get(1).getPlaybook()).isSameAs(playbook);
        }
    }
}
