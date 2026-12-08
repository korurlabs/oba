package com.korur.oba.shrine.keysequence.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.shrine.keysequence.constant.service.KeySequenceServiceLogConstant.*;

import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.keysequence.dto.response.KeySequencePrefixResponse;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.mapper.KeySequenceMapper;
import com.korur.oba.shrine.keysequence.repository.KeySequenceRepository;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;

/**
 * Purpose:
 * Implements {@link KeySequenceQueryService}: reads the prefix in force for new keys of a kind in an organization.
 *
 * Bigger picture:
 * Runs within a read-only transaction, or joins the caller's. The prefix is read as a scalar, so no entity enters the
 * persistence context, and an organization without a row for a kind reads as the default of {@link KeySequenceKind},
 * the one place the defaults live.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class KeySequenceQueryServiceImpl implements KeySequenceQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KeySequenceQueryServiceImpl.class);

    // Reads the saved prefix of an organization and kind.
    private final KeySequenceRepository keySequenceRepository;

    // Shapes each kind and its prefix into a response entry.
    private final KeySequenceMapper keySequenceMapper;

    // Records each read, so a surprising prefix can be traced to its request.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns the prefix in force for new keys of a kind in the organization.
     *
     * Bigger picture:
     * A create reads it after it took the number, inside the same transaction, so a prefix change that committed first
     * is used. The prefix read of the organization uses it to show the prefixes before any were saved.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param kind           the kind whose prefix is read
     * @return the saved prefix, or the kind's default prefix when the organization saved none
     */
    @Override
    public String getPrefix(UUID organizationId, KeySequenceKind kind) {
        // Record which organization's prefix of which kind is asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, KEY_PREFIX_READING, organizationId, kind);
        // The saved prefix, or the kind's default when the organization never saved one.
        String prefix = keySequenceRepository.findPrefixByOrganizationIdAndKind(organizationId, kind)
                .orElse(kind.getDefaultPrefix());
        // Record the prefix the next key of the kind will use.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, KEY_PREFIX_READ, organizationId, kind, prefix);
        return prefix;
    }

    /**
     * Purpose:
     * Returns the prefix in force for every key kind of the organization, in the order of {@link KeySequenceKind}.
     *
     * Bigger picture:
     * Each kind is read through {@link #getPrefix}, so a kind the organization never saved answers its default and
     * the list always holds every kind.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @return one entry per kind, in enum order
     */
    @Override
    public List<KeySequencePrefixResponse> listPrefixes(UUID organizationId) {
        // Record which organization's key prefixes are asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, KEY_PREFIXES_LISTING, organizationId);
        // The prefix in force for every kind, a never saved one as its default.
        List<KeySequencePrefixResponse> prefixes = buildPrefixOfEveryKind(organizationId);
        // Record how many kinds came back.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, KEY_PREFIXES_LISTED, organizationId, prefixes.size());
        return prefixes;
    }

    /**
     * Builds one entry per key kind, in enum order, each with the prefix in force for the organization.
     *
     * @param organizationId the organization of the request
     * @return one entry per kind, in enum order
     */
    private List<KeySequencePrefixResponse> buildPrefixOfEveryKind(UUID organizationId) {
        List<KeySequencePrefixResponse> prefixes = new ArrayList<>();
        // Read every kind, so a kind the organization never saved still answers its default.
        for (KeySequenceKind kind : KeySequenceKind.values()) {
            String prefix = getPrefix(organizationId, kind);
            prefixes.add(keySequenceMapper.toPrefixResponse(kind, prefix));
        }
        return prefixes;
    }
}
