package com.korur.oba.apps.skills.dutyjournal.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.duty.constant.DutyConstant;
import com.korur.oba.apps.skills.dutyjournal.constant.DutyJournalConstant;
import com.korur.oba.apps.skills.dutyjournal.constant.DutyJournalExceptionLogConstant;
import com.korur.oba.apps.skills.dutyjournal.dto.internal.DutyJournalTextsInternal;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Holds the checks of a new journal entry: its texts can be stored as written, and its agent run may add another one.
 *
 * Bigger picture:
 * An entry can not be corrected afterwards, so a bad text is refused before anything is stored. A refusal names the
 * text by its error code only: the texts may repeat what a customer wrote, so none reaches a log line or an answer.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@Component
@RequiredArgsConstructor
public class DutyJournalValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyJournalValidator.class);
    private static final Pattern CONTENT = Pattern.compile(DutyConstant.CONTENT_PATTERN);
    private static final Pattern STORABLE_TEXT = Pattern.compile(DutyJournalConstant.STORABLE_TEXT_PATTERN);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Refuses the texts of a new entry when one of them is missing, too long or can not be stored as written.
     *
     * Bigger picture:
     * Each text has its own error code, so the agent knows which one to correct. The first bad text decides the code.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param runId the agent run that adds the entry
     * @param texts the texts as the agent wrote them
     * @throws ValidationException if a text is missing, too long or can not be stored
     */
    public void ensureTextsStorable(UUID runId, DutyJournalTextsInternal texts) {
        // The entry must say what the agent saw.
        ensureTextStorable(runId, texts.observation(), ExceptionDomainSkillsError.VAL_DUTY_JOURNAL_OBSERVATION_INVALID);
        // The entry must say what the agent did.
        ensureTextStorable(runId, texts.action(), ExceptionDomainSkillsError.VAL_DUTY_JOURNAL_ACTION_INVALID);
        // The entry must say why the agent did it.
        ensureTextStorable(runId, texts.reason(), ExceptionDomainSkillsError.VAL_DUTY_JOURNAL_REASON_INVALID);
    }

    /**
     * Purpose:
     * Refuses another entry of an agent run that already added as many as one run may.
     *
     * Bigger picture:
     * It keeps a run that repeats itself from flooding the journal. The count is only right when the caller holds the
     * lock on the duty, because otherwise a second call can add an entry after the count.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param runId           the agent run that adds the entry
     * @param entriesOfTheRun how many entries the run already added
     * @throws ConflictException if the run already added the most entries it may
     */
    public void ensureRunHasRoomForEntry(UUID runId, long entriesOfTheRun) {
        // A run at the maximum has no room. One above it is refused too, so no wrong count opens the journal again.
        if (entriesOfTheRun >= DutyJournalConstant.MAX_ENTRIES_PER_RUN) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DutyJournalExceptionLogConstant.RUN_FULL, runId,
                    entriesOfTheRun);
            throw new ConflictException(ExceptionDomainSkillsError.STA_DUTY_JOURNAL_RUN_FULL);
        }
    }

    private void ensureTextStorable(UUID runId, String text, ExceptionDomainSkillsError refusal) {
        // A text must be there, fit its column, show something and hold only what the database stores unchanged. The
        // length is counted in characters, as the column counts them, and comes first, so no pattern reads a huge text.
        if (text == null
                || text.codePointCount(0, text.length()) > DutyJournalConstant.TEXT_MAX_LENGTH
                || !CONTENT.matcher(text).matches()
                || !STORABLE_TEXT.matcher(text).matches()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DutyJournalExceptionLogConstant.ENTRY_TEXT_NOT_STORABLE,
                    runId, refusal.getCode());
            throw new ValidationException(refusal);
        }
    }
}
