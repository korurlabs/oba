package com.korur.oba.apps.skills.account.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.account.dto.request.AccountQueryRequest;
import com.korur.oba.apps.skills.account.dto.response.AccountDetailResponse;
import com.korur.oba.apps.skills.account.dto.response.AccountListResponse;
import com.korur.oba.apps.skills.account.entity.Account;
import com.korur.oba.apps.skills.account.entity.AccountUser;
import com.korur.oba.apps.skills.account.enums.AccountProvider;

/**
 * Reads accounts and their user links. Other domains use it for the accounts of a user,
 * never the account tables.
 */
public interface AccountQueryService {

    /**
     * Lists the accounts of the organization with their users, machine counts and current usage,
     * ordered by account email, provider organization name and id. Not paged.
     *
     * @param organizationId the organization of the request
     * @param request        the filters
     * @return the accounts; an organization without accounts gives an empty list
     */
    List<AccountListResponse> getAccounts(UUID organizationId, AccountQueryRequest request);

    /**
     * Reads one account of the organization with its users, machine counts and current usage.
     *
     * @param organizationId the organization of the request
     * @param accountId      the account
     * @return the account
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when the
     *         organization has no such account, including an account of another organization
     */
    AccountDetailResponse getAccount(UUID organizationId, UUID accountId);

    /**
     * Lists the account links of each given user, with the account loaded, ordered by account
     * email and provider organization name.
     *
     * @param organizationId the organization of the users
     * @param userIds        the users; may be empty
     * @return the links per user id; a user without accounts has no entry
     */
    Map<UUID, List<AccountUser>> getUserAccounts(UUID organizationId, Collection<UUID> userIds);

    /**
     * Purpose:
     * Looks up an account of the organization by its id.
     *
     * Bigger picture:
     * The session list filters by an account through this method. An account of another organization is not found,
     * the same as an unknown id, so the filter then matches no session and reveals nothing about other organizations.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the request
     * @param accountId      the account
     * @return the account, or empty when the organization has no such account
     */
    Optional<Account> findEntityById(UUID organizationId, UUID accountId);

    /**
     * Purpose:
     * Reads the {@link AccountProvider#CLAUDE} accounts of the organization with one of the emails, in one query.
     *
     * Bigger picture:
     * A list of sessions names the account each session ran under. Sessions copy the email of the Claude account they
     * ran on, so only Claude accounts can match one, and a page without emails asks nothing.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the request
     * @param accountEmails  the normalized account emails; may be empty
     * @return the accounts; an empty list without a query when no email is given
     */
    List<Account> findEntitiesByEmails(UUID organizationId, Collection<String> accountEmails);
}
