package com.korur.oba.shrine.keysequence.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.shrine.keysequence.constant.service.KeySequenceServiceLogConstant.*;

import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.dto.request.KeySequencePrefixRequest;
import com.korur.oba.shrine.keysequence.dto.request.KeySequencePrefixesUpdateRequest;
import com.korur.oba.shrine.keysequence.dto.response.KeySequencePrefixResponse;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.repository.KeySequenceRepository;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;
import com.korur.oba.shrine.keysequence.validator.KeySequenceValidator;

/**
 * Purpose:
 * Implements {@link KeySequenceService}: hands out key numbers and saves key prefixes, one sequence per organization
 * and kind.
 *
 * Bigger picture:
 * Each counter is raised only by its atomic upsert ({@link KeySequenceRepository#incrementAndGetCounter}), and the
 * entity maps the counter read-only, so a prefix save never writes back a counter it read before a concurrent create.
 * A prefix is saved by the atomic upsert of {@link KeySequenceRepository#upsertPrefix}, so a first prefix save and a
 * first create of a kind cannot both insert its row. The organization admin or owner role for a prefix change is
 * checked by the endpoint before these methods run.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Service
@RequiredArgsConstructor
public class KeySequenceServiceImpl implements KeySequenceService {

    // Prefix that tags every log line of this service.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KeySequenceServiceImpl.class);

    // Raises the counters and saves the prefixes with atomic statements.
    private final KeySequenceRepository keySequenceRepository;

    // Reads back the prefixes in force after an update.
    private final KeySequenceQueryService keySequenceQueryService;

    // Refuses an update that names a kind twice.
    private final KeySequenceValidator keySequenceValidator;

    // Logs each issued number and each prefix change.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Hands out the next number of a kind in the organization, from 1, through the atomic counter upsert, which
     * creates the row with the kind's default prefix when the organization has none.
     *
     * Bigger picture:
     * Runs only inside the create's transaction ({@link Propagation#MANDATORY}).
     * {@link KeySequenceRepository#incrementAndGetCounter} holds the row lock of the organization and kind until the
     * transaction ends, so concurrent creates of one kind get distinct numbers, creates of other kinds do not wait, and
     * a failed create rolls its number back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param kind           the kind of item being created
     * @return the new number
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextNumber(UUID organizationId, KeySequenceKind kind) {
        // Record which organization's counter of which kind a create asks.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, NUMBER_ISSUING, organizationId, kind);
        // Raise the counter in one atomic upsert, whose row lock makes a concurrent create of the kind wait for this one.
        int number = keySequenceRepository.incrementAndGetCounter(organizationId, kind.name(), kind.getDefaultPrefix());
        // Record the number handed out, so a gap in the keys can be traced to a create that rolled back.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, NUMBER_ISSUED, organizationId, kind, number);
        return number;
    }

    /**
     * Purpose:
     * Saves the prefix of new keys of a kind in the organization through the atomic prefix upsert, and logs the change
     * from the old prefix.
     *
     * Bigger picture:
     * Runs only inside the prefix update's transaction ({@link Propagation#MANDATORY}), so an update that fails on a
     * later prefix saves none of them. The upsert creates the row with counter 0 when the organization has none for
     * the kind, and otherwise leaves the counter as it is. The old prefix is read before the write only for the log
     * line, which is the trace of who changed which prefix.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who saves the prefix, recorded in the log
     * @param organizationId the organization of the request
     * @param kind           the kind whose prefix changes
     * @param prefix         the new prefix, already validated by the request
     * @return the saved prefix
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String setPrefix(User user, UUID organizationId, KeySequenceKind kind, String prefix) {
        // Record who changes which prefix and where.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, KEY_PREFIX_CHANGING, user.getId(), organizationId, kind);
        // The prefix in force before the change, the kind's default when the organization never saved one.
        String oldPrefix = keySequenceRepository.findPrefixByOrganizationIdAndKind(organizationId, kind)
                .orElse(kind.getDefaultPrefix());
        // Save the new prefix in one atomic upsert; the counter goes on, so existing keys stay unique.
        String savedPrefix = keySequenceRepository.upsertPrefix(organizationId, kind.name(), prefix);
        // Record the change with the user, the trace of who changed the keys of new items.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, KEY_PREFIX_CHANGED, user.getId(), organizationId, kind,
                oldPrefix, savedPrefix);
        return savedPrefix;
    }

    /**
     * Saves the key prefixes of the kinds named in the request and answers the prefixes now in force.
     *
     * Step 1 - Check the request:
     * A kind given twice is refused before anything is written, so the saved prefix never depends on the order of
     * the list.
     *
     * Step 2 - Save each prefix:
     * Every entry goes through {@link #setPrefix} inside this one transaction, so a failure on a later entry saves
     * none of them. Kinds left out keep their prefix.
     *
     * Step 3 - Answer the prefixes in force:
     * All kinds are read back, a never saved one as its default, so the answer is the same list the read returns.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who saves the prefixes, recorded in the log
     * @param organizationId the organization of the request
     * @param request        the new prefixes, checked by their field annotations
     * @return one entry per kind, in enum order
     */
    @Override
    @Transactional
    public List<KeySequencePrefixResponse> updatePrefixes(User user, UUID organizationId,
            KeySequencePrefixesUpdateRequest request) {
        // Record who changes the key prefixes, where and how many.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, KEY_PREFIXES_UPDATING, user.getId(), organizationId,
                request.prefixes().size());
        // Refuse a kind given twice before any write.
        keySequenceValidator.ensureKindsUnique(organizationId, request);
        // Save each prefix in this transaction; each save logs its old and new prefix.
        saveEachPrefix(user, organizationId, request);
        // Read back every kind, so the answer matches the read of the key prefixes.
        List<KeySequencePrefixResponse> prefixes = keySequenceQueryService.listPrefixes(organizationId);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, KEY_PREFIXES_UPDATED, user.getId(), organizationId,
                request.prefixes().size());
        return prefixes;
    }

    /**
     * Saves the prefix of every kind named in the request through {@link #setPrefix}, in the order of the request.
     *
     * @param user           the admin who saves the prefixes, recorded in the log
     * @param organizationId the organization of the request
     * @param request        the new prefixes, already checked for a kind given twice
     */
    private void saveEachPrefix(User user, UUID organizationId, KeySequencePrefixesUpdateRequest request) {
        // Save each entry in the caller's transaction; each save logs its old and new prefix.
        for (KeySequencePrefixRequest entry : request.prefixes()) {
            setPrefix(user, organizationId, entry.kind(), entry.prefix());
        }
    }
}
