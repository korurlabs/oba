package com.korur.oba.apps.skills.dutyjournal.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.dutyjournal.dto.response.DutyJournalEntryListResponse;
import com.korur.oba.apps.skills.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.dojo.util.TextUtil;

/**
 * Purpose:
 * Maps the stored entries of a duty's journal to the rows a person reads.
 *
 * Bigger picture:
 * The three texts are untrusted output of an agent. {@link TextUtil#showHiddenCharacters} marks their hidden characters
 * only in what is served, so the stored entry stays as the run sent it. An entry carries everything a row shows, so
 * nothing is looked up here.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@Component
public class DutyJournalEntryMapper {

    /**
     * Purpose:
     * Maps the entries of a page to the rows of the list, in the given order, with hidden characters shown as markers.
     *
     * Bigger picture:
     * The caller has already put the entries in the order the reader sees, so that order is kept. A page without
     * entries gives an empty list.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param entries the entries of the page, in the order to keep; may be empty
     * @return one row per entry, in the same order
     */
    public List<DutyJournalEntryListResponse> toListResponses(List<DutyJournalEntry> entries) {
        // One row per entry, in the given order
        return buildRows(entries);
    }

    /** One row per entry, in the given order, with the hidden characters of its texts shown as markers. */
    private List<DutyJournalEntryListResponse> buildRows(List<DutyJournalEntry> entries) {
        List<DutyJournalEntryListResponse> rows = new ArrayList<>();
        // Every entry of the page becomes one row.
        for (DutyJournalEntry entry : entries) {
            // Hidden characters could hide or reorder words, so the reader sees a marker in their place.
            rows.add(DutyJournalEntryListResponse.builder()
                    .id(entry.getId())
                    .runId(entry.getRunId())
                    .createdAt(entry.getCreatedAt())
                    .observation(TextUtil.showHiddenCharacters(entry.getObservation()))
                    .action(TextUtil.showHiddenCharacters(entry.getAction()))
                    .reason(TextUtil.showHiddenCharacters(entry.getReason()))
                    .build());
        }
        return rows;
    }
}
