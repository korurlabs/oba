package com.korur.oba.apps.kazan.playbook.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;

/**
 * Purpose:
 * Puts the runbooks of a create or update request on the playbook's managed runbook set.
 *
 * Bigger picture:
 * The set is the plain join table kazan.playbook_runbooks, so it is mutated in place, never replaced, and Hibernate
 * writes only the join rows that change. The runbooks were loaded and checked by the playbook validator (live
 * runbooks of the organization, each once) before this runs. After an update the set is exactly the request's
 * runbooks; their order is not kept, since the agent decides which apply and their order. The controls the
 * playbook implements are set the same way, as a whole set.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-17
 */
@Component
public class PlaybookMapperHelper {

    /**
     * Purpose:
     * Adds the checked runbooks of a create request to a new playbook.
     *
     * Bigger picture:
     * Called by the playbook create after the simple fields are mapped and before the save, which writes the join
     * rows with the playbook.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param playbook the new playbook, from PlaybookMapper.toEntity
     * @param runbooks the runbooks the validator loaded for the request
     */
    public void setCreateRelations(Playbook playbook, List<Runbook> runbooks) {
        playbook.getRunbooks().addAll(runbooks);
    }

    /**
     * Purpose:
     * Makes the runbook set of a stored playbook exactly the checked runbooks of an update request.
     *
     * Bigger picture:
     * A runbook that stays keeps its join row: only the runbooks that left are removed and only the new ones added,
     * so an update that keeps the set writes no join row. Runbooks are compared by ID, since the stored set and the
     * validator's read may hold different instances of one runbook.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param playbook the stored playbook
     * @param runbooks the runbooks the validator loaded for the request
     */
    public void setUpdateRelations(Playbook playbook, List<Runbook> runbooks) {
        Set<UUID> runbooksThatStay = collectIds(runbooks);
        // Note which runbooks leave and which are already in the set.
        List<Runbook> runbooksToRemove = new ArrayList<>();
        Set<UUID> runbooksAlreadyInSet = new HashSet<>();
        for (Runbook storedRunbook : playbook.getRunbooks()) {
            if (runbooksThatStay.contains(storedRunbook.getId())) {
                runbooksAlreadyInSet.add(storedRunbook.getId());
            } else {
                runbooksToRemove.add(storedRunbook);
            }
        }
        // Remove after the walk over the set, which may not change while it is read.
        for (Runbook runbookToRemove : runbooksToRemove) {
            playbook.getRunbooks().remove(runbookToRemove);
        }
        // Add the runbooks that are new to the playbook.
        for (Runbook runbook : runbooks) {
            if (!runbooksAlreadyInSet.contains(runbook.getId())) {
                playbook.getRunbooks().add(runbook);
            }
        }
    }

    /**
     * Purpose:
     * Makes the playbook's controls exactly the checked ones, changing the managed set in place.
     *
     * Bigger picture:
     * Called by the playbook create and update after the playbook validator has checked the controls. The set is
     * mutated, never replaced, so Hibernate keeps tracking it and writes the join rows on the next flush.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param playbook the new or stored playbook
     * @param controls the checked controls the playbook implements
     */
    public void setControls(Playbook playbook, List<ComplianceControl> controls) {
        // Replace the controls as a whole.
        playbook.getControls().clear();
        playbook.getControls().addAll(controls);
    }

    private static Set<UUID> collectIds(List<Runbook> runbooks) {
        Set<UUID> ids = new HashSet<>();
        for (Runbook runbook : runbooks) {
            ids.add(runbook.getId());
        }
        return ids;
    }
}
