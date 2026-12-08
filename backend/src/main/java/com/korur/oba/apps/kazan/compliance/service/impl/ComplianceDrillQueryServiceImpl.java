package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDrillServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDrillObjective;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillObjectiveResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDrill;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceDrillMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDrillRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDrillQueryService;
import com.korur.oba.apps.kazan.compliance.service.CompliancePlaybookQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceDrillSpecification;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceDrillValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Reads the drills of an organization: the register, one detail, the drill entity for the run feature and the keys
 * of the drills that block the delete of a playbook or a risk.
 *
 * Bigger picture:
 * Read-only transactions. The keys of risks and controls come from their repositories in this domain and the
 * playbook keys from the playbook query service, each once per list, so the register costs a fixed number of
 * queries. Today is the UTC date of the clock, so the overdue state is the same for every viewer.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceDrillQueryServiceImpl implements ComplianceDrillQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDrillQueryServiceImpl.class);

    // Reads the organization's drills.
    private final ComplianceDrillRepository drillRepository;

    // Reads the keys of the risks the drills test.
    private final ComplianceRiskRepository riskRepository;

    // Reads the keys of the controls the objectives prove.
    private final ComplianceControlRepository controlRepository;

    // Reads the keys of the playbooks the drills exercise.
    private final CompliancePlaybookQueryService playbookQueryService;

    // Builds the list rows and the detail.
    private final ComplianceDrillMapper drillMapper;

    // Refuses a single read of a drill the organization does not have, with one 404.
    private final ComplianceDrillValidator drillValidator;

    // Loads the assignee, reviewer and last editor of a drill for its detail.
    private final ComplianceUserLookup userLookup;

    // Turns the sortBy and direction of the request into a Spring sort.
    private final SortResolver sortResolver;

    // UTC clock that decides what today is for the overdue state.
    private final Clock clock;

    // Records each read, so a slow or surprising answer can be traced to its request.
    private final LoggingService loggingService;

    @Override
    public List<ComplianceDrillListResponse> listDrills(UUID organizationId, ComplianceDrillQueryRequest query) {
        // Record which organization asks for its drills.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DRILLS_LISTING, organizationId);
        // Work out today in UTC, which decides which drills are overdue.
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        // Read the organization's drills that match the filters, in the order asked for.
        List<ComplianceDrill> matchingDrills = drillRepository.findAll(
                ComplianceDrillSpecification.filterBy(organizationId, query, today), sortResolver.toSort(query));
        // Describe every drill with its risk and playbook keys and its overdue state, in the same order.
        List<ComplianceDrillListResponse> drillList = buildDrillList(organizationId, matchingDrills, today);
        // Record how many drills the list shows.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DRILLS_LISTED, organizationId, drillList.size());
        return drillList;
    }

    @Override
    public ComplianceDrillDetailResponse getDrill(UUID organizationId, UUID drillId) {
        // Record which drill is asked for and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DRILL_READING, drillId, organizationId);
        // Load the live drill of this organization; a deleted or foreign drill is answered as missing.
        ComplianceDrill drill = drillValidator.ensureDrillExists(organizationId, drillId);
        // Answer with the same detail a write of the drill returns.
        ComplianceDrillDetailResponse drillDetail = toDetailResponse(drill);
        // Record that the drill was read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DRILL_READ, drillId, organizationId);
        return drillDetail;
    }

    @Override
    public ComplianceDrillDetailResponse toDetailResponse(ComplianceDrill drill) {
        // Record which drill's detail is built.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DRILL_DETAIL_BUILDING, drill.getId(),
                drill.getOrganizationId());
        // Read the keys of the drill's risk and playbook.
        String riskKey = findRiskKeys(drill.getOrganizationId(), List.of(drill)).get(drill.getRiskId());
        String playbookKey = findPlaybookKeys(drill.getOrganizationId(), List.of(drill)).get(drill.getPlaybookId());
        // Describe every objective with the key of its control, in order.
        List<ComplianceDrillObjectiveResponse> objectives = buildObjectives(drill);
        // Load the assignee, reviewer and last editor; a deleted user leaves no name.
        Map<UUID, User> people = findPeople(drill);
        // Work out whether the next run is late, by today in UTC.
        boolean overdue = isOverdue(drill, LocalDate.now(clock.withZone(ZoneOffset.UTC)));
        // Put the detail together.
        ComplianceDrillDetailResponse drillDetail = drillMapper.toDetailResponse(drill, riskKey, playbookKey,
                objectives, people.get(drill.getAssigneeId()), people.get(drill.getReviewerId()),
                people.get(drill.getUpdatedById()), overdue);
        // Record how many objectives the detail shows.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DRILL_DETAIL_BUILT, drill.getId(),
                drill.getOrganizationId(), objectives.size());
        return drillDetail;
    }

    @Override
    public ComplianceDrill getEntityById(UUID organizationId, UUID drillId) {
        // Record which drill another feature asks for and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DRILL_READING, drillId, organizationId);
        // Load the live drill of this organization; a deleted or foreign drill is answered as missing.
        ComplianceDrill drill = drillValidator.ensureDrillExists(organizationId, drillId);
        // Record that the drill was read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DRILL_READ, drillId, organizationId);
        return drill;
    }

    @Override
    public List<String> getKeysByPlaybookId(UUID organizationId, UUID playbookId) {
        // Record which playbook the drill keys are asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DRILL_KEYS_BY_PLAYBOOK_READING, playbookId,
                organizationId);
        // Name the live drills of the organization that exercise the playbook, by number.
        List<String> drillKeys = selectKeys(
                drillRepository.findByOrganizationIdAndPlaybookIdOrderByNumberAsc(organizationId, playbookId));
        // Record how many drills use the playbook.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DRILL_KEYS_BY_PLAYBOOK_READ, playbookId, organizationId,
                drillKeys.size());
        return drillKeys;
    }

    @Override
    public List<String> getKeysByRiskId(UUID organizationId, UUID riskId) {
        // Record which risk the drill keys are asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DRILL_KEYS_BY_RISK_READING, riskId, organizationId);
        // Name the live drills of the organization that test the risk, by number.
        List<String> drillKeys = selectKeys(
                drillRepository.findByOrganizationIdAndRiskIdOrderByNumberAsc(organizationId, riskId));
        // Record how many drills test the risk.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DRILL_KEYS_BY_RISK_READ, riskId, organizationId,
                drillKeys.size());
        return drillKeys;
    }

    private List<ComplianceDrillListResponse> buildDrillList(UUID organizationId, List<ComplianceDrill> drills,
                                                             LocalDate today) {
        Map<UUID, String> riskKeys = findRiskKeys(organizationId, drills);
        Map<UUID, String> playbookKeys = findPlaybookKeys(organizationId, drills);
        List<ComplianceDrillListResponse> drillList = new ArrayList<>();
        // Describe every drill in the order of the query, with the keys read once for the whole list.
        for (ComplianceDrill drill : drills) {
            drillList.add(drillMapper.toListResponse(drill, riskKeys.get(drill.getRiskId()),
                    playbookKeys.get(drill.getPlaybookId()), isOverdue(drill, today)));
        }
        return drillList;
    }

    private Map<UUID, String> findRiskKeys(UUID organizationId, List<ComplianceDrill> drills) {
        Set<UUID> riskIds = new LinkedHashSet<>();
        // Every drill names one risk; several drills may share it.
        for (ComplianceDrill drill : drills) {
            riskIds.add(drill.getRiskId());
        }
        Map<UUID, String> riskKeys = new HashMap<>();
        // Without drills there is no risk to look up, so no query runs.
        if (riskIds.isEmpty()) {
            return riskKeys;
        }
        // Deleted risks are left out by the soft delete mapping; a risk of another organization is never shown.
        for (ComplianceRisk risk : riskRepository.findAllById(riskIds)) {
            if (organizationId.equals(risk.getOrganizationId())) {
                riskKeys.put(risk.getId(), risk.getKey());
            }
        }
        return riskKeys;
    }

    private Map<UUID, String> findPlaybookKeys(UUID organizationId, List<ComplianceDrill> drills) {
        Set<UUID> playbookIds = new LinkedHashSet<>();
        // Every drill names one playbook; several drills may share it.
        for (ComplianceDrill drill : drills) {
            playbookIds.add(drill.getPlaybookId());
        }
        return playbookQueryService.getKeysByIds(organizationId, playbookIds);
    }

    private List<ComplianceDrillObjectiveResponse> buildObjectives(ComplianceDrill drill) {
        Map<UUID, String> controlKeys = findControlKeys(drill);
        List<ComplianceDrillObjectiveResponse> objectives = new ArrayList<>();
        // Keep the stored order, which is the order a run grades the objectives in.
        for (ComplianceDrillObjective objective : drill.getObjectives()) {
            objectives.add(drillMapper.toObjectiveResponse(objective, controlKeys.get(objective.controlId())));
        }
        return objectives;
    }

    private Map<UUID, String> findControlKeys(ComplianceDrill drill) {
        Set<UUID> controlIds = new LinkedHashSet<>();
        // Every objective names one control; several objectives may share it.
        for (ComplianceDrillObjective objective : drill.getObjectives()) {
            controlIds.add(objective.controlId());
        }
        Map<UUID, String> controlKeys = new HashMap<>();
        // A deleted control is not found, so its objective shows no key.
        for (ComplianceControl control : controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(
                drill.getOrganizationId(), controlIds)) {
            controlKeys.put(control.getId(), control.getKey());
        }
        return controlKeys;
    }

    private Map<UUID, User> findPeople(ComplianceDrill drill) {
        List<UUID> people = new ArrayList<>();
        people.add(drill.getAssigneeId());
        people.add(drill.getReviewerId());
        people.add(drill.getUpdatedById());
        // The lookup skips a null ID, which a deleted editor leaves behind, and asks the identity domain once.
        return userLookup.usersByIds(people);
    }

    private static boolean isOverdue(ComplianceDrill drill, LocalDate today) {
        // A drill without a due day is never late.
        if (drill.getNextDueOn() == null) {
            return false;
        }
        return drill.getNextDueOn().isBefore(today);
    }

    private static List<String> selectKeys(List<ComplianceDrill> drills) {
        List<String> drillKeys = new ArrayList<>();
        // Keep the order of the query, which is the drill number.
        for (ComplianceDrill drill : drills) {
            drillKeys.add(drill.getKey());
        }
        return drillKeys;
    }
}
