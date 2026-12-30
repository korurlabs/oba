package com.korur.oba.apps.skills.machine.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.machine.constant.MachineConstant;
import com.korur.oba.apps.skills.machine.constant.service.MachineServiceLogConstant;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.machine.dto.request.MachineQueryRequest;
import com.korur.oba.apps.skills.machine.dto.response.MachineAccountSummaryResponse;
import com.korur.oba.apps.skills.machine.dto.response.MachineResponse;
import com.korur.oba.apps.skills.machine.dto.response.MachineUserSummaryResponse;
import com.korur.oba.apps.skills.machine.dto.response.embedded.MachineUsageResponse;
import com.korur.oba.apps.skills.machine.entity.Machine;
import com.korur.oba.apps.skills.machine.enums.MachineStatus;
import com.korur.oba.apps.skills.machine.mapper.MachineMapper;
import com.korur.oba.apps.skills.machine.repository.MachineRepository;
import com.korur.oba.apps.skills.machine.service.MachineQueryService;
import com.korur.oba.apps.skills.machine.service.MachineUsageQueryService;
import com.korur.oba.apps.skills.machine.specification.MachineSpecification;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.skills.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.skills.session.dto.response.SessionCountSummaryResponse;
import com.korur.oba.apps.skills.session.service.SessionCountQueryService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MachineQueryServiceImpl implements MachineQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MachineQueryServiceImpl.class);

    private final MachineRepository machineRepository;
    private final MachineUsageQueryService machineUsageQueryService;
    private final SessionCountQueryService sessionCountQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final MachineMapper machineMapper;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    public List<MachineResponse> getMachines(SessionReaderInternal reader, UUID organizationId, MachineQueryRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, MachineServiceLogConstant.LISTING_MACHINES, organizationId, request);

        Sort sort = Sort.by(MachineConstant.FIELD_USER_FIRST_NAME)
                .and(Sort.by(MachineConstant.FIELD_USER_LAST_NAME))
                .and(Sort.by(MachineConstant.FIELD_USER_EMAIL))
                .and(Sort.by(MachineConstant.FIELD_MACHINE_NAME))
                .and(Sort.by(CommonConstant.ID));
        List<Machine> machines = machineRepository.findAll(MachineSpecification.filterBy(organizationId, request), sort);

        // The usage and the session counts of the whole list come in one query each instead of one per machine.
        List<UUID> machineIds = machines.stream().map(Machine::getId).toList();
        Map<UUID, MachineUsageResponse> usageByMachine = machineUsageQueryService.usageFor(organizationId, machines, Instant.now(clock));
        Map<UUID, SessionCountSummaryResponse> sessionsByMachine = sessionCountQueryService.countByMachines(organizationId, machineIds);
        // Only the counts the reader may see; the mapper reads the live tokens and the membership statuses
        // for the list.
        Map<UUID, Long> sessionCounts = selectReadableSessionCounts(reader, machines, sessionsByMachine);
        return machineMapper.toResponses(machines, usageByMachine, sessionCounts);
    }

    @Override
    public MachineResponse getMachine(SessionReaderInternal reader, UUID organizationId, UUID machineId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, MachineServiceLogConstant.READING_MACHINE, machineId, organizationId);
        // Looked up within the organization, so a machine of another organization answers the
        // same 404 as an unknown id.
        Machine machine = machineRepository.findByIdAndOrganizationId(machineId, organizationId).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, MachineServiceLogConstant.MACHINE_NOT_FOUND, machineId, organizationId);
            return new NotFoundException(ExceptionDomainSkillsError.NOT_RESOURCE_FOUND,
                    Map.of(MachineConstant.FIELD_MACHINE_ID, machineId.toString()));
        });
        MachineUsageResponse usage = machineUsageQueryService.usageFor(machine, Instant.now(clock));
        Map<UUID, SessionCountSummaryResponse> sessionsByMachine = sessionCountQueryService.countByMachines(organizationId,
                List.of(machineId));
        // The count only where the reader may see it; the mapper reads the machine's live token and whether its
        // user is still a member here.
        Map<UUID, Long> sessionCounts = selectReadableSessionCounts(reader, List.of(machine), sessionsByMachine);
        return machineMapper.toResponse(machine, usage, sessionCounts.get(machineId));
    }

    /**
     * The session count of each machine whose count the reader may see, by machine id, 0 for a machine without
     * sessions. The count of another member's machine tells how much that member works, so it shows only where
     * the reader may read the sessions of the machine's user; a machine whose count is hidden has no entry.
     */
    private Map<UUID, Long> selectReadableSessionCounts(SessionReaderInternal reader, List<Machine> machines,
            Map<UUID, SessionCountSummaryResponse> sessionsByMachine) {
        Map<UUID, Long> sessionCounts = new HashMap<>();
        // Every machine is judged on its own, since its user decides whether the count shows.
        for (Machine machine : machines) {
            // A hidden count stays out of the map, so the machine shows none.
            if (!reader.canRead(machine.getUser().getId())) {
                loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, MachineServiceLogConstant.SESSION_COUNT_HIDDEN,
                        machine.getId());
                continue;
            }
            SessionCountSummaryResponse sessionSummary = sessionsByMachine.get(machine.getId());
            // A machine that recorded no session has no summary and counts 0.
            if (sessionSummary == null) {
                sessionCounts.put(machine.getId(), 0L);
                continue;
            }
            sessionCounts.put(machine.getId(), sessionSummary.sessions());
        }
        return sessionCounts;
    }

    @Override
    public Map<UUID, MachineUserSummaryResponse> getUserSummaries(UUID organizationId, Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return machineRepository.summarizeByUserIds(organizationId, userIds).stream()
                .map(machineMapper::toUserSummaryResponse)
                .collect(Collectors.toMap(MachineUserSummaryResponse::userId, Function.identity()));
    }

    @Override
    public Map<UUID, MachineAccountSummaryResponse> getAccountSummaries(UUID organizationId, Collection<UUID> accountIds) {
        if (accountIds.isEmpty()) {
            return Map.of();
        }
        return machineRepository.summarizeByAccountIds(organizationId, accountIds).stream()
                .map(machineMapper::toAccountSummaryResponse)
                .collect(Collectors.toMap(MachineAccountSummaryResponse::accountId, Function.identity()));
    }

    @Override
    public Map<UUID, String> getMachineNames(UUID organizationId, Collection<UUID> machineIds) {
        if (machineIds.isEmpty()) {
            return Map.of();
        }
        return machineRepository.findAllById(machineIds).stream()
                .filter(machine -> machine.getOrganizationId().equals(organizationId))
                .collect(Collectors.toMap(Machine::getId, Machine::getMachineName));
    }

    @Override
    public Optional<MachinePrincipal> findActivePrincipal(UUID organizationId, UUID machineId, UUID tokenId) {
        Optional<Machine> found = machineRepository.findByIdAndOrganizationId(machineId, organizationId);
        if (found.isEmpty() || found.get().getStatus() != MachineStatus.ACTIVE) {
            return Optional.empty();
        }
        User user = found.get().getUser();
        // Ingest skips the request's user and membership checks, so an agent that is disabled or no longer
        // an active member is refused here, before its token records anything. The agent itself is off, so
        // the 401, after which its recorder waits for a new token, is the right answer. A person keeps the
        // user and membership checks of each delivery call alone. A disabled organization is refused by
        // ingest instead, under the machine lock, with a 403 that the recorder retries: the disable is
        // reversible, and every member's recorder has to resume once the organization is enabled again.
        if (AgentValidator.isAgent(user)) {
            if (user.getStatus() != UserStatus.ACTIVE) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, MachineServiceLogConstant.MACHINE_USER_NOT_ACTIVE,
                        machineId, organizationId);
                return Optional.empty();
            }
            Optional<OrganizationMember> member = organizationMemberQueryService.findMember(organizationId, user.getId());
            if (member.isEmpty() || member.get().getStatus() != OrganizationMemberStatus.ACTIVE) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE,
                        MachineServiceLogConstant.MACHINE_MEMBERSHIP_NOT_ACTIVE, machineId, organizationId);
                return Optional.empty();
            }
        }
        return Optional.of(machineMapper.toPrincipal(found.get(), tokenId));
    }
}
