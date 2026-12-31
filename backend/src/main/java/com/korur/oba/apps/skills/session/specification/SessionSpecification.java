package com.korur.oba.apps.skills.session.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

// 3. Java SDK
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.apps.skills.account.entity.Account;
import com.korur.oba.apps.skills.session.constant.SessionConstant;
import com.korur.oba.apps.skills.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.skills.session.dto.request.SessionQueryRequest;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.apps.skills.session.entity.SessionHandoffSnapshot;
import com.korur.oba.apps.skills.session.entity.SessionLink;
import com.korur.oba.apps.skills.session.enums.SessionLinkKind;

/**
 * Filters of the wall, the sessions a reader may read, and the handoff snapshots of a feature.
 * Every query is limited to one organization.
 */
public final class SessionSpecification {

    private SessionSpecification() {
    }

    private static Specification<Session> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    private static Specification<Session> byOrganization(UUID organizationId) {
        if (organizationId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(SessionConstant.FIELD_ORGANIZATION_ID), organizationId);
    }

    private static Specification<Session> byRepository(UUID repositoryId) {
        if (repositoryId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(SessionConstant.FIELD_REPOSITORY_ID), repositoryId);
    }

    private static Specification<Session> byUser(UUID userId) {
        if (userId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(SessionConstant.FIELD_USER_ID), userId);
    }

    private static Specification<Session> byMachine(UUID machineId) {
        if (machineId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(SessionConstant.FIELD_MACHINE_ID), machineId);
    }

    private static Specification<Session> byModel(String model) {
        if (model == null || model.isBlank()) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(SessionConstant.FIELD_MODEL), model);
    }

    private static Specification<Session> byAccountOrganizationUuid(String accountOrganizationUuid) {
        if (accountOrganizationUuid == null || accountOrganizationUuid.isBlank()) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(SessionConstant.FIELD_ACCOUNT_ORGANIZATION_UUID),
                accountOrganizationUuid);
    }

    private static Specification<Session> byEnded(Boolean ended) {
        if (ended == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(SessionConstant.FIELD_ENDED), ended);
    }

    /**
     * Purpose:
     * The sessions that ran under one {@link Account}: the account email and provider organization the session copied
     * when it started equal the account's, null matching null.
     *
     * Bigger picture:
     * Sessions hold no account id, and the unique key of an account makes this at most one account per session.
     * Without an account filter every session passes; an account filter whose account the organization does not have
     * matches none.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    private static Specification<Session> byAccount(UUID accountId, Account account) {
        // Without an account filter every session passes.
        if (accountId == null) {
            return noOp();
        }
        // An unknown account, or one of another organization, matches no session.
        if (account == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        String accountEmail = account.getAccountEmail();
        String accountOrganizationUuid = account.getAccountOrganizationUuid();
        // An account without a provider organization matches only sessions that recorded none.
        if (accountOrganizationUuid == null) {
            return (root, query, cb) -> cb.and(cb.equal(root.get(SessionConstant.FIELD_ACCOUNT_EMAIL), accountEmail),
                    cb.isNull(root.get(SessionConstant.FIELD_ACCOUNT_ORGANIZATION_UUID)));
        }
        return (root, query, cb) -> cb.and(cb.equal(root.get(SessionConstant.FIELD_ACCOUNT_EMAIL), accountEmail),
                cb.equal(root.get(SessionConstant.FIELD_ACCOUNT_ORGANIZATION_UUID), accountOrganizationUuid));
    }

    /**
     * Matches the title, the branch or the key of a linked Kazan ticket, case ignored. The
     * wildcards of LIKE are escaped, so a search for "a_b" matches only that text.
     */
    public static Specification<Session> searchSpecification(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(SessionConstant.LIKE_SPECIAL_CHARACTERS_PATTERN, SessionConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = SessionConstant.LIKE_WILDCARD + escaped + SessionConstant.LIKE_WILDCARD;
        return (root, query, cb) -> {
            Subquery<UUID> ticketMatch = query.subquery(UUID.class);
            Root<SessionLink> link = ticketMatch.from(SessionLink.class);
            ticketMatch.select(link.get(CommonConstant.ID)).where(
                    cb.equal(link.get(SessionConstant.FIELD_SESSION), root),
                    cb.equal(link.get(SessionConstant.FIELD_KIND), SessionLinkKind.KAZAN_TICKET),
                    cb.like(cb.lower(link.get(SessionConstant.FIELD_REFERENCE)), pattern, SessionConstant.LIKE_ESCAPE));
            return cb.or(
                    cb.like(cb.lower(root.get(SessionConstant.FIELD_TITLE)), pattern, SessionConstant.LIKE_ESCAPE),
                    cb.like(cb.lower(root.get(SessionConstant.FIELD_BRANCH)), pattern, SessionConstant.LIKE_ESCAPE),
                    cb.exists(ticketMatch));
        };
    }

    /**
     * Limits sessions to the ones the reader may read: every session for an OWNER or ADMIN, otherwise
     * those recorded by the reader or an agent they own now.
     */
    private static Specification<Session> byReader(SessionReaderInternal reader) {
        if (reader.readsEverySession()) {
            return noOp();
        }
        return (root, query, cb) -> root.get(SessionConstant.FIELD_USER_ID).in(reader.userIds());
    }

    /**
     * The sessions of the organization the reader may read. {@link #filterBy} narrows it further, so a
     * user filter naming someone the reader may not read gives an empty page, not their sessions.
     *
     * @param organizationId the organization of the request
     * @param reader         whose sessions the caller may read
     * @return the specification
     */
    public static Specification<Session> readableBy(UUID organizationId, SessionReaderInternal reader) {
        return byOrganization(organizationId).and(byReader(reader));
    }

    /**
     * The sessions that pass every filter of the request. It narrows {@link #readableBy}, which limits
     * the list to one organization and to the sessions the reader may read.
     *
     * @param account the account of the request's accountId, resolved by the caller; null when the request
     *                names none or the organization has no such account
     * @param request the filters
     * @return the specification
     */
    public static Specification<Session> filterBy(Account account, SessionQueryRequest request) {
        return byRepository(request.getRepositoryId())
                .and(byUser(request.getUserId()))
                .and(byMachine(request.getMachineId()))
                .and(byModel(request.getModel()))
                .and(byAccountOrganizationUuid(request.getAccountOrganizationUuid()))
                .and(byEnded(request.getEnded()))
                .and(byAccount(request.getAccountId(), account))
                .and(searchSpecification(request.getSearch()));
    }

    /**
     * The handoff snapshots below handoffs/{feature}/ of the repository's sessions the reader may read.
     * A handoff quotes the work of the session that wrote it, so a snapshot of a session the reader may
     * not read is left out, and the newest readable snapshot of a path stands for it. The wildcards of
     * LIKE in the feature are escaped, so a feature "a_b" never matches "axb".
     *
     * @param reader         whose sessions the caller may read
     * @param organizationId the organization of the repository
     * @param repositoryId   the repository whose sessions wrote the snapshots
     * @param feature        the feature directory below handoffs/
     * @return the specification
     */
    public static Specification<SessionHandoffSnapshot> featureHandoffSnapshots(SessionReaderInternal reader,
            UUID organizationId, UUID repositoryId, String feature) {
        String prefix = feature.replaceAll(SessionConstant.LIKE_SPECIAL_CHARACTERS_PATTERN, SessionConstant.LIKE_ESCAPED_REPLACEMENT)
                + SessionConstant.HANDOFF_DIRECTORY_SEPARATOR + SessionConstant.LIKE_WILDCARD;
        return (root, query, cb) -> {
            Join<SessionHandoffSnapshot, Session> session = root.join(SessionConstant.FIELD_SESSION);
            Predicate inFeature = cb.and(
                    cb.equal(session.get(SessionConstant.FIELD_ORGANIZATION_ID), organizationId),
                    cb.equal(session.get(SessionConstant.FIELD_REPOSITORY_ID), repositoryId),
                    cb.like(root.get(SessionConstant.FIELD_PATH), prefix, SessionConstant.LIKE_ESCAPE));
            // An OWNER or ADMIN reads the snapshots of every session; anyone else only those of readable sessions.
            if (reader.readsEverySession()) {
                return inFeature;
            }
            return cb.and(inFeature, session.get(SessionConstant.FIELD_USER_ID).in(reader.userIds()));
        };
    }
}
