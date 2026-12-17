package com.korur.oba.apps.kazan.runbook.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookCreateRequest;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookStepRequest;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookUpdateRequest;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.entity.RunbookStep;

/**
 * Purpose:
 * Puts the steps of a create or update request on the runbook's managed step list.
 *
 * Bigger picture:
 * The steps are child rows owned by the runbook with orphan removal, so the list is mutated in place, never
 * replaced, and each step points back at its runbook. The place of a step in the request is its stored position.
 * An update replaces the list as a whole: after it, the stored steps are exactly the request's steps in the
 * request's order, and step IDs in the request are not read. The linked controls and assets are set the same way,
 * as whole sets.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-17
 */
@Component
@RequiredArgsConstructor
public class RunbookMapperHelper {

    // Builds and copies the step rows with stripped texts.
    private final RunbookMapper runbookMapper;

    /**
     * Purpose:
     * Adds the steps of a create request to a new runbook, at positions 0 to n-1.
     *
     * Bigger picture:
     * Called by the runbook create after the simple fields are mapped and before the save, which cascades the steps.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param request  the create request
     * @param runbook  the new runbook, from RunbookMapper.toEntity
     */
    public void setCreateRelations(RunbookCreateRequest request, Runbook runbook) {
        List<RunbookStepRequest> stepRequests = request.steps();
        // Every step joins the runbook at its place in the request.
        for (int position = 0; position < stepRequests.size(); position++) {
            addStep(runbook, stepRequests.get(position), position);
        }
    }

    /**
     * Purpose:
     * Replaces the steps of a stored runbook with the steps of an update request.
     *
     * Bigger picture:
     * Every stored step leaves the managed list and is deleted by orphan removal, and the request's steps join it as
     * new rows at positions 0 to n-1. The changed list also raises the runbook's version. The unique key on
     * (runbook_id, position) is checked at commit, so the order in which Hibernate writes the deletes and inserts
     * does not matter.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param request  the update request
     * @param runbook  the stored runbook
     */
    public void setUpdateRelations(RunbookUpdateRequest request, Runbook runbook) {
        List<RunbookStepRequest> stepRequests = request.steps();
        // The managed list is mutated, never replaced, so orphan removal deletes the steps that leave it.
        runbook.getSteps().clear();
        // Every step of the request joins the runbook at its place in the request.
        for (int position = 0; position < stepRequests.size(); position++) {
            addStep(runbook, stepRequests.get(position), position);
        }
    }

    /**
     * Purpose:
     * Makes the runbook's controls and assets exactly the checked ones, changing the managed sets in place.
     *
     * Bigger picture:
     * Called by the runbook create and update after {@link com.korur.oba.apps.kazan.runbook.validator.RunbookLinkValidator}
     * has checked the links. The sets are mutated, never replaced, so Hibernate keeps tracking them and writes the
     * join rows on the next flush.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param runbook  the new or stored runbook
     * @param controls the checked controls the runbook implements
     * @param assets   the checked assets the runbook acts on
     */
    public void setLinks(Runbook runbook, List<ComplianceControl> controls, List<ComplianceAsset> assets) {
        // Replace the controls as a whole.
        runbook.getControls().clear();
        runbook.getControls().addAll(controls);
        // Replace the assets as a whole.
        runbook.getAssets().clear();
        runbook.getAssets().addAll(assets);
    }

    private void addStep(Runbook runbook, RunbookStepRequest stepRequest, int position) {
        RunbookStep step = runbookMapper.toStepEntity(stepRequest, position);
        step.setRunbook(runbook);
        runbook.getSteps().add(step);
    }
}
