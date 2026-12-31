package com.korur.oba.apps.kaya.dutyaction.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.duty.constant.DutyConstant;
import com.korur.oba.apps.kaya.dutyaction.constant.DutyActionProposalConstant;
import com.korur.oba.apps.kaya.dutyaction.constant.DutyActionProposalExceptionLogConstant;
import com.korur.oba.apps.kaya.dutyaction.dto.internal.DutyActionProposalInternal;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;
import com.korur.oba.apps.kaya.dutyjournal.constant.DutyJournalConstant;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Holds the checks of a new proposed action: its kind is on the list, its values are an object of texts, its content
 * can be stored as written, it keeps the fixed rules of its kind, its agent run may propose another one, and its duty
 * does not have the same action yet.
 *
 * Bigger picture:
 * A proposal is the untrusted output of an agent. A refusal names the bad part by its error code only: the content may
 * repeat what a customer wrote, so none of it reaches a log line or an answer. These checks cover fixed rules only,
 * not whether the action is a good idea. The reviewer agent judges that, and
 * {@link com.korur.oba.apps.kaya.dutyaction.service.DutyActionVerdictService} stores its verdict. No proposal is run
 * yet. An accepted text is kept exactly as written. The reason and the expectation can hold characters that their
 * reader does not see, such as a zero-width space, a mark that turns the reading direction or a control character that
 * a terminal acts on. Whoever shows a proposal must make those visible or harmless.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@Component
@RequiredArgsConstructor
public class DutyActionProposalValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyActionProposalValidator.class);
    private static final Pattern VALUE_NAME = Pattern.compile(DutyActionProposalConstant.VALUE_NAME_PATTERN);
    private static final Pattern CONTENT = Pattern.compile(DutyConstant.CONTENT_PATTERN);
    private static final Pattern STORABLE_TEXT = Pattern.compile(DutyJournalConstant.STORABLE_TEXT_PATTERN);
    private static final Pattern VISIBLE_TEXT = Pattern.compile(CommonConstant.VISIBLE_TEXT_PATTERN);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Gives the kind of action with exactly the given name, and refuses a name that is not on the list.
     *
     * Bigger picture:
     * An agent may only propose an action from {@link DutyActionKind}. {@link DutyActionKind#valueOf(String)} is not
     * used, because the message of its exception repeats what the agent sent.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param runId the agent run that proposes the action
     * @param kind  the name of the kind as the agent wrote it
     * @return the kind with that name
     * @throws ValidationException if the name is missing or not on the list
     */
    public DutyActionKind ensureKindOnTheList(UUID runId, String kind) {
        // Look for the kind that the agent named.
        DutyActionKind kindOnTheList = findKindByName(kind);
        // Without a kind nobody knows what to do, so the proposal is refused.
        if (kindOnTheList == null) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DutyActionProposalExceptionLogConstant.PROPOSAL_NOT_ALLOWED, runId,
                    ExceptionDomainKayaError.VAL_DUTY_ACTION_KIND_UNKNOWN.getCode());
            throw new ValidationException(ExceptionDomainKayaError.VAL_DUTY_ACTION_KIND_UNKNOWN);
        }
        return kindOnTheList;
    }

    /**
     * Purpose:
     * Refuses the values of a proposal when they are not a JSON object that holds only texts.
     *
     * Bigger picture:
     * The values arrive as any JSON. A number or a nested object is refused and not turned into text, because a
     * stored proposal must hold exactly what the agent wrote. An object without values passes here:
     * {@link #ensureContentStorable(UUID, DutyActionProposalInternal)} refuses it.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param runId  the agent run that proposes the action
     * @param values the values as the agent wrote them
     * @throws ValidationException if the values are not an object, are too many or are not all texts
     */
    public void ensureValuesAreTexts(UUID runId, JsonNode values) {
        // The values must be an object that is not too large. This comes first, so no value of a huge object is read.
        ensureObjectOfAllowedSize(runId, values);
        // Every value in the object must be a text.
        ensureEveryValueIsText(runId, values);
    }

    /**
     * Purpose:
     * Refuses the content of a proposal when its values, its reason or its expectation break a rule or can not be
     * stored as written.
     *
     * Bigger picture:
     * The values, the reason and the expectation each have their own error code, so the agent knows which part to
     * correct. The first bad part decides the code. Content that passes is not changed or trimmed. It can still hold
     * invisible characters: {@link #ensureRulesOfKindKept(UUID, DutyActionKind, Map)} refuses them in the values, and
     * they stay allowed in the reason and the expectation.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param runId    the agent run that proposes the action
     * @param proposal the proposal as the agent wrote it
     * @throws ValidationException if the values, the reason or the expectation are not allowed
     */
    public void ensureContentStorable(UUID runId, DutyActionProposalInternal proposal) {
        // The action needs values, but not more than one proposal may hold. This comes first, so no later step reads
        // values that are missing.
        ensureNumberOfValuesAllowed(runId, proposal.values());
        // Every value must have a plain name.
        ensureEveryNameAllowed(runId, proposal.values());
        // Every value must say something and be storable as written.
        ensureEveryTextStorable(runId, proposal.values().values(),
                ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUES_INVALID);
        // The proposal must say why the agent wants the action.
        ensureEveryTextStorable(runId, Collections.singletonList(proposal.reason()),
                ExceptionDomainKayaError.VAL_DUTY_ACTION_REASON_INVALID);
        // The proposal must say what the agent expects of the action.
        ensureEveryTextStorable(runId, Collections.singletonList(proposal.expectation()),
                ExceptionDomainKayaError.VAL_DUTY_ACTION_EXPECTATION_INVALID);
    }

    /**
     * Purpose:
     * Refuses the values of a proposal when they do not have exactly the names that its kind takes, or when one of them
     * holds a character that its reader can not see.
     *
     * Bigger picture:
     * A missing name leaves open what the action is about, and an added one would store a text that no rule covers. A
     * hidden character makes a value say something else than its reader sees. The names are checked first, so they
     * decide the code when both rules are broken. The caller must first pass
     * {@link #ensureContentStorable(UUID, DutyActionProposalInternal)}, which refuses missing values and limits the
     * length of a text.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param runId  the agent run that proposes the action
     * @param kind   the kind of the proposed action
     * @param values the values as the agent wrote them, as a text for each name
     * @throws ValidationException if the names are not those of the kind or a value holds a hidden character
     */
    public void ensureRulesOfKindKept(UUID runId, DutyActionKind kind, Map<String, String> values) {
        // The values must have the names that the kind takes, no more and no fewer.
        ensureNamesOfKind(runId, kind, values);
        // Every value must show its reader all that it holds.
        ensureEveryValueVisible(runId, values);
    }

    /**
     * Purpose:
     * Refuses another proposal of an agent run that already made as many as one run may.
     *
     * Bigger picture:
     * It keeps a run that repeats itself from storing proposals without end. The count is only right while the caller
     * holds the lock on the duty, because otherwise a second call can add a proposal after the count.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param runId             the agent run that proposes the action
     * @param proposalsOfTheRun how many proposals the run already made
     * @throws ConflictException if the run already made the most proposals it may
     */
    public void ensureRunHasRoomForProposal(UUID runId, long proposalsOfTheRun) {
        // A run at the maximum has no room. One above it is refused too, so no wrong count lets the run go on.
        if (proposalsOfTheRun >= DutyActionProposalConstant.MAX_PROPOSALS_PER_RUN) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DutyActionProposalExceptionLogConstant.RUN_FULL, runId,
                    proposalsOfTheRun);
            throw new ConflictException(ExceptionDomainKayaError.STA_DUTY_ACTION_RUN_FULL);
        }
    }

    /**
     * Purpose:
     * Refuses an action that was already proposed for the duty.
     *
     * Bigger picture:
     * A duty holds the same action only once, whichever run proposes it and for whatever reason. The answer to whether
     * it was proposed is only right while the caller holds the lock on the duty, because otherwise a second call can
     * propose the same action after the lookup.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param runId           the agent run that proposes the action
     * @param dutyId          the duty that the run works for
     * @param alreadyProposed whether the duty already has a proposal with the same kind and values
     * @throws ConflictException if the duty already has this action
     */
    public void ensureActionNotProposedYet(UUID runId, UUID dutyId, boolean alreadyProposed) {
        // The duty already has this action, so a second one would only repeat it.
        if (alreadyProposed) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DutyActionProposalExceptionLogConstant.ACTION_ALREADY_PROPOSED, runId, dutyId);
            throw new ConflictException(ExceptionDomainKayaError.STA_DUTY_ACTION_ALREADY_PROPOSED);
        }
    }

    private DutyActionKind findKindByName(String name) {
        // Compare the name with every kind on the list.
        for (DutyActionKind candidate : DutyActionKind.values()) {
            // Only the exact name counts, so another case or an extra space names no kind.
            if (candidate.name().equals(name)) {
                return candidate;
            }
        }
        return null;
    }

    private void ensureObjectOfAllowedSize(UUID runId, JsonNode values) {
        // Missing values, another kind of JSON and too many values are all refused as one rule, so they share a code.
        if (values == null
                || !values.isObject()
                || values.size() > DutyActionProposalConstant.MAX_VALUES_PER_PROPOSAL) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DutyActionProposalExceptionLogConstant.PROPOSAL_NOT_ALLOWED, runId,
                    ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUES_INVALID.getCode());
            throw new ValidationException(ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUES_INVALID);
        }
    }

    private void ensureEveryValueIsText(UUID runId, JsonNode values) {
        // Check every value of the object.
        for (JsonNode value : values.values()) {
            // Only a JSON text counts, so a number, a boolean, a null, a list and an object are refused.
            if (!value.isString()) {
                loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                        DutyActionProposalExceptionLogConstant.PROPOSAL_NOT_ALLOWED, runId,
                        ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUES_INVALID.getCode());
                throw new ValidationException(ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUES_INVALID);
            }
        }
    }

    private void ensureNumberOfValuesAllowed(UUID runId, Map<String, String> values) {
        // Missing values, none at all and too many are all refused as one rule, so they share a code.
        if (values == null
                || values.size() < DutyActionProposalConstant.MIN_VALUES_PER_PROPOSAL
                || values.size() > DutyActionProposalConstant.MAX_VALUES_PER_PROPOSAL) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DutyActionProposalExceptionLogConstant.PROPOSAL_NOT_ALLOWED, runId,
                    ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUES_INVALID.getCode());
            throw new ValidationException(ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUES_INVALID);
        }
    }

    private void ensureEveryNameAllowed(UUID runId, Map<String, String> values) {
        // Check the name of every value.
        for (String name : values.keySet()) {
            // The whole name must fit the pattern, so a line break at its end is refused too.
            if (name == null || !VALUE_NAME.matcher(name).matches()) {
                loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                        DutyActionProposalExceptionLogConstant.PROPOSAL_NOT_ALLOWED, runId,
                        ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUES_INVALID.getCode());
                throw new ValidationException(ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUES_INVALID);
            }
        }
    }

    private void ensureNamesOfKind(UUID runId, DutyActionKind kind, Map<String, String> values) {
        // A missing, an added and a differently spelled name all make the set of names another one.
        if (!kind.valueNames().equals(values.keySet())) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DutyActionProposalExceptionLogConstant.PROPOSAL_NOT_ALLOWED, runId,
                    ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUE_NAMES_WRONG.getCode());
            throw new ValidationException(ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUE_NAMES_WRONG);
        }
    }

    private void ensureEveryValueVisible(UUID runId, Map<String, String> values) {
        // Check the text of every value.
        for (String text : values.values()) {
            // One hidden character anywhere in the text is enough to refuse it.
            if (!VISIBLE_TEXT.matcher(text).matches()) {
                loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                        DutyActionProposalExceptionLogConstant.PROPOSAL_NOT_ALLOWED, runId,
                        ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUE_NOT_VISIBLE.getCode());
                throw new ValidationException(ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUE_NOT_VISIBLE);
            }
        }
    }

    private void ensureEveryTextStorable(UUID runId, Collection<String> texts, ExceptionDomainKayaError refusal) {
        // Check every text of this part of the proposal.
        for (String text : texts) {
            // A text must be there, not be too long, show something and hold only what the database stores unchanged.
            // The length is counted in characters and comes first, so no pattern reads a huge text.
            if (text == null
                    || text.codePointCount(0, text.length()) > DutyJournalConstant.TEXT_MAX_LENGTH
                    || !CONTENT.matcher(text).matches()
                    || !STORABLE_TEXT.matcher(text).matches()) {
                loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                        DutyActionProposalExceptionLogConstant.PROPOSAL_NOT_ALLOWED, runId, refusal.getCode());
                throw new ValidationException(refusal);
            }
        }
    }
}
