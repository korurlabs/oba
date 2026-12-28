package com.korur.oba.apps.kaya.dutyjournal.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyjournal.constant.service.DutyJournalServiceLogConstant;
import com.korur.oba.apps.kaya.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.apps.kaya.dutyjournal.repository.DutyJournalEntryRepository;
import com.korur.oba.apps.kaya.dutyjournal.service.DutyJournalQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Reads the latest entries of a duty's journal through the journal's own repository.
 *
 * Bigger picture:
 * Every read names the organization next to the duty, so a duty of another organization shows no entry. The logs hold
 * the duty and the number of entries, never a text, because a text may repeat what a customer wrote.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DutyJournalQueryServiceImpl implements DutyJournalQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyJournalQueryServiceImpl.class);

    private final DutyJournalEntryRepository dutyJournalEntryRepository;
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
}
