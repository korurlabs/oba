package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDrillConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDrillExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.CompliancePlaybookConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDrillObjective;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDrill;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePlaybook;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDrillRepository;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePlaybookRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Holds the checks of the drill writes and reads: the drill exists in the organization, an update is based on the
 * stored version, the risk, playbook and objective controls are live items of the organization, the assignee is an
 * agent its routine can fire, and the reviewer is a person who is an active member.
 *
 * Bigger picture:
 * Called by the drill command and query services as one step each. The risk, playbook and controls are plain IDs on
 * the drill (the controls inside its JSONB objectives), so these checks keep a drill from naming another
 * organization's or a deleted item; the composite foreign keys repeat the organization check for the risk and
 * playbook. The assignee check uses the same rule the agent work applies at every fire, so a drill never names an
 * agent that could not run it. Reads only compliance repositories and the shrine services of agents and members, so
 * no compliance service depends on it in a cycle.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Component
@RequiredArgsConstructor
public class ComplianceDrillValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDrillValidator.class);

    // The member roles a reviewer may hold: every person member except a guest.
    private static final Set<OrganizationMemberRole> REVIEWER_ROLES = Set.of(OrganizationMemberRole.OWNER,
            OrganizationMemberRole.ADMIN, OrganizationMemberRole.MEMBER);

    // Reads live drills scoped by organization.
    private final ComplianceDrillRepository drillRepository;

    // Reads live risks scoped by organization.
    private final ComplianceRiskRepository riskRepository;

    // Reads live playbooks scoped by organization.
    private final CompliancePlaybookRepository playbookRepository;

    // Reads the controls of the organization.
    private final ComplianceControlRepository controlRepository;

    // Says whether an agent's routine can be fired now.
    private final AgentRoutineService agentRoutineService;

    // Lists the person members of the organization with an active membership.
    private final OrganizationMemberQueryService organizationMemberQueryService;

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns the live drill of the organization with this ID, or refuses with 404.
     *
     * Bigger picture:
     * Another organization's or a deleted drill reads as missing, so its existence does not leak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param drillId        the drill ID
     * @return the drill
     * @throws NotFoundException if the organization has no live drill with this ID
     */
    public ComplianceDrill ensureDrillExists(UUID organizationId, UUID drillId) {
        Optional<ComplianceDrill> drill = drillRepository.findByIdAndOrganizationId(drillId, organizationId);
        // Another organization's drill reads as missing, so its existence does not leak.
        if (drill.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceDrillExceptionLogConstant.DRILL_NOT_FOUND,
                    drillId, organizationId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_DRILL_FOUND,
                    Map.of(ComplianceDrillConstant.FIELD_DRILL_ID, drillId));
        }
        return drill.get();
    }

    /**
     * Purpose:
     * Refuses an update based on another version than the stored one, with 409 and the stored version.
     *
     * Bigger picture:
     * No admin silently overwrites another admin's edit of the same drill.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param drill          the stored drill
     * @param version        the version the client read
     * @throws ConflictException if the versions differ
     */
    public void ensureVersion(UUID organizationId, ComplianceDrill drill, long version) {
        // The client read the stored version, so its change may go through.
        if (version == drill.getVersion()) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceDrillExceptionLogConstant.VERSION_OUTDATED,
                drill.getId(), organizationId, version, drill.getVersion());
        Map<String, Object> errorValues = new HashMap<>();
        errorValues.put(ComplianceDrillConstant.FIELD_DRILL_ID, drill.getId().toString());
        errorValues.put(ComplianceDrillConstant.FIELD_VERSION, drill.getVersion());
        throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_DRILL_VERSION_OUTDATED, errorValues);
    }

    /**
     * Purpose:
     * Refuses a risk that is no live risk of the organization, with 422.
     *
     * Bigger picture:
     * A drill tests the treatment of one risk of its own organization; a deleted risk has no treatment left to test.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param riskId         the risk the drill names
     * @throws ValidationException if the organization has no live risk with this ID
     */
    public void ensureRiskUsable(UUID organizationId, UUID riskId) {
        Optional<ComplianceRisk> risk = riskRepository.findByIdAndOrganizationId(riskId, organizationId);
        // A live risk of the organization may be tested.
        if (risk.isPresent()) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceDrillExceptionLogConstant.DRILL_RISK_NOT_FOUND,
                riskId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_DRILL_RISK_NOT_FOUND,
                Map.of(ComplianceRiskConstant.FIELD_RISK_ID, riskId));
    }

    /**
     * Purpose:
     * Refuses a playbook that is no live playbook of the organization, with 422.
     *
     * Bigger picture:
     * A run copies the steps of the playbook at Start, so the drill must name a playbook its organization still has.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param playbookId     the playbook the drill names
     * @throws ValidationException if the organization has no live playbook with this ID
     */
    public void ensurePlaybookUsable(UUID organizationId, UUID playbookId) {
        Optional<CompliancePlaybook> playbook = playbookRepository.findByIdAndOrganizationId(playbookId,
                organizationId);
        // A live playbook of the organization may be exercised.
        if (playbook.isPresent()) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceDrillExceptionLogConstant.DRILL_PLAYBOOK_NOT_FOUND, playbookId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_PLAYBOOK_NOT_FOUND,
                Map.of(CompliancePlaybookConstant.FIELD_PLAYBOOK_ID, playbookId));
    }

    /**
     * Purpose:
     * Refuses objectives whose controls are not all controls of the organization, with 422 naming the wrong IDs.
     *
     * Bigger picture:
     * A completed run becomes evidence on these controls, so each must be a control of the drill's organization.
     * Duplicate IDs count once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param objectives     the objectives the drill names
     * @throws ValidationException if a control is no control of the organization
     */
    public void ensureObjectiveControlsExist(UUID organizationId, List<ComplianceDrillObjective> objectives) {
        Set<UUID> unknownControls = findUnknownControls(organizationId, objectives);
        // Every control was found, so every objective proves a control of the organization.
        if (unknownControls.isEmpty()) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceDrillExceptionLogConstant.DRILL_CONTROLS_NOT_FOUND, unknownControls, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_CONTROL_NOT_FOUND,
                Map.of(ComplianceDrillConstant.FIELD_CONTROL_IDS, new ArrayList<>(unknownControls)));
    }

    /**
     * Purpose:
     * Refuses an assignee that is no agent of the organization its routine can fire now, with 422.
     *
     * Bigger picture:
     * Start queues one agent run for the assignee, and the agent work fires only an agent with a routine and an
     * active owner. Checking the same rule here keeps a drill from naming a person or a silent agent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param assigneeId     the agent the drill names
     * @throws ValidationException if the agent cannot be fired
     */
    public void ensureAssigneeFireable(UUID organizationId, UUID assigneeId) {
        Optional<UUID> firingOwner = agentRoutineService.findFiringOwner(organizationId, assigneeId);
        // An agent with an owner to answer for it can execute the runs.
        if (firingOwner.isPresent()) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceDrillExceptionLogConstant.DRILL_ASSIGNEE_NOT_FIREABLE, assigneeId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_DRILL_ASSIGNEE_NOT_FIREABLE,
                Map.of(ComplianceDrillConstant.FIELD_ASSIGNEE_ID, assigneeId));
    }

    /**
     * Purpose:
     * Refuses a reviewer who is no person with an active owner, admin or member membership, with 422.
     *
     * Bigger picture:
     * The reviewer follows the run and may cancel it, which an agent, a guest or a former member must not do.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param reviewerId     the user the drill names
     * @throws ValidationException if the user is no active person member
     */
    public void ensureReviewerActivePerson(UUID organizationId, UUID reviewerId) {
        Set<UUID> activePeople = organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                REVIEWER_ROLES);
        // An active person member may follow and cancel the runs.
        if (activePeople.contains(reviewerId)) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceDrillExceptionLogConstant.DRILL_REVIEWER_NOT_ACTIVE_PERSON, reviewerId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_DRILL_REVIEWER_NOT_ACTIVE_PERSON,
                Map.of(ComplianceDrillConstant.FIELD_REVIEWER_ID, reviewerId));
    }

    private Set<UUID> findUnknownControls(UUID organizationId, List<ComplianceDrillObjective> objectives) {
        Set<UUID> wanted = new LinkedHashSet<>();
        // Each objective names one control; the same control may back several objectives.
        for (ComplianceDrillObjective objective : objectives) {
            wanted.add(objective.controlId());
        }
        // Every control of the organization among them leaves the set; what stays is unknown to the organization.
        for (ComplianceControl control : controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId,
                wanted)) {
            wanted.remove(control.getId());
        }
        return wanted;
    }
}
