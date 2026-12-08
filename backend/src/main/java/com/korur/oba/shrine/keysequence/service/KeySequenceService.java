package com.korur.oba.shrine.keysequence.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.dto.request.KeySequencePrefixesUpdateRequest;
import com.korur.oba.shrine.keysequence.dto.response.KeySequencePrefixResponse;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;

/**
 * Purpose:
 * Writes to the key sequences of an organization: hands out the next number of a kind and saves the prefix of a kind.
 *
 * Bigger picture:
 * Called by the creates of controls, assets, risks, evidence, policies and vulnerabilities, which join the number with
 * the prefix from {@link KeySequenceQueryService#getPrefix} into the key, and by the prefix update of the organization,
 * which saves the prefixes an admin chose. Both methods join the caller's transaction, so a failed
 * create or update rolls its write back. The implementation is
 * {@link com.korur.oba.shrine.keysequence.service.impl.KeySequenceServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public interface KeySequenceService {

    /**
     * Purpose:
     * Hands out the next number of a kind in the organization, from 1.
     *
     * Bigger picture:
     * Runs only inside the create's transaction. Concurrent creates of one kind get distinct numbers, and a failed
     * create rolls its number back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param kind           the kind of item being created
     * @return the new number
     */
    int nextNumber(UUID organizationId, KeySequenceKind kind);

    /**
     * Purpose:
     * Saves the prefix of new keys of a kind in the organization and returns the saved prefix.
     *
     * Bigger picture:
     * Runs only inside the prefix update's transaction. Existing keys keep their prefix and the counter goes on, so
     * a prefix change affects new items only.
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
    String setPrefix(User user, UUID organizationId, KeySequenceKind kind, String prefix);

    /**
     * Purpose:
     * Saves the key prefixes of the kinds named in the request, all in one transaction, and returns the prefixes now
     * in force for every kind.
     *
     * Bigger picture:
     * Serves the key prefix update of the organization. A kind left out keeps its prefix; existing keys keep theirs
     * and the counters go on. A request that names a kind twice saves nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who saves the prefixes, recorded in the log
     * @param organizationId the organization of the request
     * @param request        the new prefixes, checked by their field annotations
     * @return one entry per kind, in enum order, as the key prefix read answers
     */
    List<KeySequencePrefixResponse> updatePrefixes(User user, UUID organizationId,
            KeySequencePrefixesUpdateRequest request);
}
