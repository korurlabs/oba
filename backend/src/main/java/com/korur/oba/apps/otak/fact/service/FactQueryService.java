package com.korur.oba.apps.otak.fact.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.dto.request.FactQueryRequest;
import com.korur.oba.apps.otak.fact.dto.response.FactListResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionPublicResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Defines the reads on an organization's facts: the version of a key that is valid today, for members and agents or
 * for public content, and the filtered list of facts with all their versions, for members.
 *
 * Bigger picture:
 * The controller calls it for each read. The caller's role and app access are checked before it runs, so it does not
 * check them again; the list only adds that the caller is a person. A reader of one key gets a version that may be
 * stated as true, or a refusal, never an older version instead. The list also shows versions that may not be stated.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
 */
public interface FactQueryService {

    /**
     * Reads the approved version of a key that has not ended, whether it is public or internal.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    FactVersionResponse getValid(UUID organizationId, String key);

    /**
     * Reads the same version for public content, without its source, as the source of a public fact can be internal. An
     * internal version is refused like a fact without a valid version, also when an earlier version was public.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    FactVersionPublicResponse getValidPublic(UUID organizationId, String key);

    /**
     * Lists one page of the organization's facts that match the filters, by key, each with all its versions in every
     * status, highest version number first. The page and its total count facts, not versions. An agent is refused,
     * whatever its role.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-30
     */
    Page<FactListResponse> list(UUID organizationId, User user, FactQueryRequest request);
}
