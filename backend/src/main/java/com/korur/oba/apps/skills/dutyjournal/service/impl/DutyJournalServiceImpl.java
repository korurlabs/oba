package com.korur.oba.apps.skills.dutyjournal.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.skills.dutyjournal.constant.service.DutyJournalServiceLogConstant;
import com.korur.oba.apps.skills.dutyjournal.dto.internal.DutyJournalTextsInternal;
import com.korur.oba.apps.skills.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.apps.skills.dutyjournal.repository.DutyJournalEntryRepository;
import com.korur.oba.apps.skills.dutyjournal.service.DutyJournalService;
import com.korur.oba.apps.skills.dutyjournal.validator.DutyJournalValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Adds a journal entry while the duty and the run it belongs to are locked through {@link AgentRunQueryService}.
 *
 * Bigger picture:
 * All adds for one duty wait for the same lock, so they run one after the other and each counts the entries of the one
 * before. The logs hold ids only, never a text, because a text may repeat what a customer wrote.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@Service
@RequiredArgsConstructor
public class DutyJournalServiceImpl implements DutyJournalService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyJournalServiceImpl.class);

    private final DutyJournalEntryRepository dutyJournalEntryRepository;
    private final DutyJournalValidator dutyJournalValidator;
    private final AgentRunQueryService agentRunQueryService;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DutyJournalEntry addEntry(User agent, UUID runId, DutyJournalTextsInternal texts) {
        // Record which run wants to add an entry, to explain a call that waits for the lock.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyJournalServiceLogConstant.ENTRY_ADDING, runId);
        // Refuse a text that can not be stored as written before anything is locked.
        dutyJournalValidator.ensureTextsStorable(runId, texts);
        // Only the agent's own running duty run may write. Its duty and the run stay as they are until the entry is
        // stored.
        AgentRun lockedRun = agentRunQueryService.lockRunningDutyRun(agent, runId);
        // Count only after the lock: another add for this duty may have just taken the last place. A count before the
        // lock would miss that entry, and the run could get more entries than it may add.
        long entriesOfTheRun = dutyJournalEntryRepository.countByRunId(lockedRun.getId());
        // Refuse a run that already added as many entries as one run may.
        dutyJournalValidator.ensureRunHasRoomForEntry(lockedRun.getId(), entriesOfTheRun);
        // The locked run says whose journal this is, and the texts stay exactly as the agent wrote them.
        DutyJournalEntry newEntry = DutyJournalEntry.builder()
                .organizationId(lockedRun.getOrganizationId())
                .dutyId(lockedRun.getDutyId())
                .runId(lockedRun.getId())
                .observation(texts.observation())
                .action(texts.action())
                .reason(texts.reason())
                .build();
        // Write the entry now, so it comes back with its id and time, and a refusal by the database shows up here.
        DutyJournalEntry storedEntry = dutyJournalEntryRepository.saveAndFlush(newEntry);
        // Record the new entry as a business event, by its ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DutyJournalServiceLogConstant.ENTRY_STORED,
                storedEntry.getId(), storedEntry.getDutyId(), storedEntry.getRunId());
        // Record that the call is done.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyJournalServiceLogConstant.ENTRY_ADDED, runId);
        return storedEntry;
    }
}
