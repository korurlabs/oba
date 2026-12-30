package com.korur.oba.apps.skills.dutyjournal.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.duty.validator.DutyValidator;
import com.korur.oba.apps.skills.dutyjournal.constant.service.DutyJournalServiceLogConstant;
import com.korur.oba.apps.skills.dutyjournal.dto.request.DutyJournalEntryQueryRequest;
import com.korur.oba.apps.skills.dutyjournal.dto.response.DutyJournalEntryListResponse;
import com.korur.oba.apps.skills.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.apps.skills.dutyjournal.mapper.DutyJournalEntryMapper;
import com.korur.oba.apps.skills.dutyjournal.repository.DutyJournalEntryRepository;
import com.korur.oba.apps.skills.dutyjournal.service.DutyJournalQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Reads a duty's journal through the journal's own repository: for a person a page of it, shaped by the journal mapper,
 * and for another Skills domain its latest entries as they are stored.
 *
 * Bigger picture:
 * Every read names the organization next to the duty, so a duty of another organization shows no entry. In a read for
 * a person an agent is refused before the lookup, and a duty the organization does not have is refused as not found, so
 * it is not mistaken for an empty journal. The logs hold the duty, the paging and the number of entries, never a text,
 * because a text may repeat what a customer wrote.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-29
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DutyJournalQueryServiceImpl implements DutyJournalQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyJournalQueryServiceImpl.class);

    private final DutyJournalEntryRepository dutyJournalEntryRepository;
    private final DutyJournalEntryMapper dutyJournalEntryMapper;
    private final DutyValidator dutyValidator;
    private final AgentValidator agentValidator;
    private final SortResolver sortResolver;
    private final LoggingService loggingService;

    @Override
    public List<DutyJournalEntry> findLatestEntries(UUID organizationId, UUID dutyId) {
        // Record whose journal is asked for; the log context already says in which organization.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyJournalServiceLogConstant.LATEST_ENTRIES_READING,
                dutyId);
        // A journal grows without an end, so only its newest entries are read, and only within the organization.
        List<DutyJournalEntry> latestEntries = dutyJournalEntryRepository
                .findTop50ByOrganizationIdAndDutyIdOrderByCreatedAtDescIdDesc(organizationId, dutyId);
        // Record how many entries came back, to explain a journal that looks too short.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyJournalServiceLogConstant.LATEST_ENTRIES_READ,
                dutyId, latestEntries.size());
        return latestEntries;
    }

    @Override
    public Page<DutyJournalEntryListResponse> listEntries(User user, UUID organizationId, UUID dutyId,
            DutyJournalEntryQueryRequest request) {
        // Record whose journal and which page is asked for; the log context already says who asks and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyJournalServiceLogConstant.ENTRIES_LISTING,
                dutyId, request.getPage(), request.getAmount());
        // The journal lets people check on an agent, so only a person lists it here, whatever role an agent has.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_SKILLS_DUTY_MANAGE);
        // Any other duty is refused as not found, so it does not look like a duty without entries.
        dutyValidator.ensureDutyExists(organizationId, dutyId);
        // The page to read, always newest first.
        Pageable pageable = sortResolver.toPageable(request);
        // Only the entries of this duty in the organization are read and counted.
        Page<DutyJournalEntry> entries = dutyJournalEntryRepository.findByOrganizationIdAndDutyId(
                organizationId, dutyId, pageable);
        // Show the hidden characters of the agent's texts as markers, so nothing in a row stays unseen.
        List<DutyJournalEntryListResponse> rows = dutyJournalEntryMapper.toListResponses(entries.getContent());
        // Record how many entries came back, to explain a page that looks too short.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyJournalServiceLogConstant.ENTRIES_LISTED,
                dutyId, rows.size());
        // The rows keep the paging and the total of the stored page.
        return new PageImpl<>(rows, entries.getPageable(), entries.getTotalElements());
    }
}
