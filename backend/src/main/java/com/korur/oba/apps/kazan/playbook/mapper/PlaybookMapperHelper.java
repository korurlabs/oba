package com.korur.oba.apps.kazan.playbook.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookCreateRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookRunbookRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookUpdateRequest;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.entity.PlaybookRunbook;

/**
 * Purpose:
 * Puts the runbook entries of a create or update request on the playbook's managed entry list.
 *
 * Bigger picture:
 * The entries are child rows owned by the playbook with orphan removal, so the list is mutated in place, never
 * replaced, and each entry points back at its playbook. The place of an entry in the request is its stored position.
 * An update replaces the list as a whole: after it, the stored entries are exactly the request's entries in the
 * request's order. The service checks the runbooks, each listed once, before this runs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@Component
@RequiredArgsConstructor
public class PlaybookMapperHelper {

    // Builds the entry rows with stripped conditions.
    private final PlaybookMapper playbookMapper;

    /**
     * Purpose:
     * Adds the entries of a create request to a new playbook, at positions 0 to n-1.
     *
     * Bigger picture:
     * Called by the playbook create after the simple fields are mapped and before the save, which cascades the
     * entries.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param request  the create request
     * @param playbook the new playbook, from PlaybookMapper.toEntity
     */
    public void setCreateRelations(PlaybookCreateRequest request, Playbook playbook) {
        List<PlaybookRunbookRequest> entryRequests = request.runbooks();
        // Every entry joins the playbook at its place in the request.
        for (int position = 0; position < entryRequests.size(); position++) {
            addEntry(playbook, entryRequests.get(position), position);
        }
    }

    /**
     * Purpose:
     * Replaces the entries of a stored playbook with the entries of an update request.
     *
     * Bigger picture:
     * After it, the playbook holds exactly the request's entries at positions 0 to n-1. A runbook that stays in the
     * playbook keeps its stored row, with the new position and condition, because the database allows each runbook
     * once per playbook and checks that at once, while Hibernate writes new rows before it deletes old ones. A stored
     * entry whose runbook left the request leaves the managed list and is deleted by orphan removal; a runbook new to
     * the playbook joins as a new row. The unique key on (playbook_id, position) is checked at commit, so entries may
     * swap places in one update.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param request  the update request
     * @param playbook the stored playbook
     */
    public void setUpdateRelations(PlaybookUpdateRequest request, Playbook playbook) {
        // Note which stored entry runs which runbook, so a runbook that stays keeps its row.
        Map<UUID, PlaybookRunbook> storedEntryOfEachRunbook = findStoredEntryOfEachRunbook(playbook);
        // Line the entries up in request order, reusing the stored row of each runbook that stays.
        List<PlaybookRunbook> newEntries = buildEntriesInRequestOrder(request.runbooks(), playbook,
                storedEntryOfEachRunbook);
        // The managed list is mutated, never replaced, so orphan removal deletes the entries that left it.
        playbook.getRunbooks().clear();
        playbook.getRunbooks().addAll(newEntries);
    }

    private static Map<UUID, PlaybookRunbook> findStoredEntryOfEachRunbook(Playbook playbook) {
        Map<UUID, PlaybookRunbook> storedEntryOfEachRunbook = new HashMap<>();
        for (PlaybookRunbook entry : playbook.getRunbooks()) {
            storedEntryOfEachRunbook.put(entry.getRunbookId(), entry);
        }
        return storedEntryOfEachRunbook;
    }

    private List<PlaybookRunbook> buildEntriesInRequestOrder(List<PlaybookRunbookRequest> entryRequests,
                                                             Playbook playbook,
                                                             Map<UUID, PlaybookRunbook> storedEntryOfEachRunbook) {
        List<PlaybookRunbook> newEntries = new ArrayList<>();
        for (int position = 0; position < entryRequests.size(); position++) {
            PlaybookRunbookRequest entryRequest = entryRequests.get(position);
            PlaybookRunbook storedEntry = storedEntryOfEachRunbook.get(entryRequest.runbookId());
            // A runbook the playbook already runs keeps its row and takes the new place and condition.
            if (storedEntry != null) {
                playbookMapper.updateRunbookEntity(storedEntry, entryRequest, position);
                newEntries.add(storedEntry);
            } else {
                newEntries.add(buildEntry(playbook, entryRequest, position));
            }
        }
        return newEntries;
    }

    private PlaybookRunbook buildEntry(Playbook playbook, PlaybookRunbookRequest entryRequest, int position) {
        PlaybookRunbook entry = playbookMapper.toRunbookEntity(entryRequest, position);
        entry.setPlaybook(playbook);
        return entry;
    }

    private void addEntry(Playbook playbook, PlaybookRunbookRequest entryRequest, int position) {
        playbook.getRunbooks().add(buildEntry(playbook, entryRequest, position));
    }
}
