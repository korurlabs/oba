package com.korur.oba.apps.kazan.playbook.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookCreateRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookStepRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookUpdateRequest;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.entity.PlaybookStep;

/**
 * Purpose:
 * Puts the steps of a create or update request on the playbook's managed step list.
 *
 * Bigger picture:
 * The steps are child rows owned by the playbook with orphan removal, so the list is mutated in place, never
 * replaced, and each step points back at its playbook. The place of a step in the request is its stored position.
 * An update replaces the list as a whole: after it, the stored steps are exactly the request's steps in the
 * request's order, and step IDs in the request are not read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Component
@RequiredArgsConstructor
public class PlaybookMapperHelper {

    // Builds and copies the step rows with stripped texts.
    private final PlaybookMapper playbookMapper;

    /**
     * Purpose:
     * Adds the steps of a create request to a new playbook, at positions 0 to n-1.
     *
     * Bigger picture:
     * Called by the playbook create after the simple fields are mapped and before the save, which cascades the steps.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param request  the create request
     * @param playbook the new playbook, from PlaybookMapper.toEntity
     */
    public void setCreateRelations(PlaybookCreateRequest request, Playbook playbook) {
        List<PlaybookStepRequest> stepRequests = request.steps();
        // Every step joins the playbook at its place in the request.
        for (int position = 0; position < stepRequests.size(); position++) {
            addStep(playbook, stepRequests.get(position), position);
        }
    }

    /**
     * Purpose:
     * Replaces the steps of a stored playbook with the steps of an update request.
     *
     * Bigger picture:
     * Every stored step leaves the managed list and is deleted by orphan removal, and the request's steps join it as
     * new rows at positions 0 to n-1. The changed list also raises the playbook's version. The unique key on
     * (playbook_id, position) is checked at commit, so the order in which Hibernate writes the deletes and inserts
     * does not matter.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param request  the update request
     * @param playbook the stored playbook
     */
    public void setUpdateRelations(PlaybookUpdateRequest request, Playbook playbook) {
        List<PlaybookStepRequest> stepRequests = request.steps();
        // The managed list is mutated, never replaced, so orphan removal deletes the steps that leave it.
        playbook.getSteps().clear();
        // Every step of the request joins the playbook at its place in the request.
        for (int position = 0; position < stepRequests.size(); position++) {
            addStep(playbook, stepRequests.get(position), position);
        }
    }

    private void addStep(Playbook playbook, PlaybookStepRequest stepRequest, int position) {
        PlaybookStep step = playbookMapper.toStepEntity(stepRequest, position);
        step.setPlaybook(playbook);
        playbook.getSteps().add(step);
    }
}
