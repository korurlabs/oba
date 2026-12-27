package com.korur.oba.apps.otak.fact.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.dto.request.FactCreateRequest;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Defines the writes on an organization's facts.
 *
 * Bigger picture:
 * The controller calls it for each write. The caller's role and app access are checked before it runs, so it does not
 * check them again.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public interface FactService {

    /**
     * Proposes a version of a fact, and creates the fact when its key is new. One proposal at a time can be open.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    FactVersionResponse propose(UUID organizationId, User user, FactCreateRequest request);
}
