package com.korur.oba.apps.skills.account.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.skills.account.constant.AccountConstant;
import com.korur.oba.apps.skills.account.constant.service.AccountServiceLogConstant;
import com.korur.oba.apps.skills.account.dto.request.AccountQueryRequest;
import com.korur.oba.apps.skills.account.dto.response.AccountDetailResponse;
import com.korur.oba.apps.skills.account.dto.response.AccountListResponse;
import com.korur.oba.apps.skills.account.entity.Account;
import com.korur.oba.apps.skills.account.entity.AccountUser;
import com.korur.oba.apps.skills.account.enums.AccountProvider;
import com.korur.oba.apps.skills.account.mapper.AccountMapper;
import com.korur.oba.apps.skills.account.repository.AccountRepository;
import com.korur.oba.apps.skills.account.repository.AccountUserRepository;
import com.korur.oba.apps.skills.account.service.AccountQueryService;
import com.korur.oba.apps.skills.account.specification.AccountSpecification;
import com.korur.oba.apps.skills.identity.helper.UserDisplayNameHelper;

/**
 * Reads accounts. User names come through the links' user relation rather than the user query
 * service, because the user views of the identity domain read accounts through this service.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AccountQueryServiceImpl implements AccountQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AccountQueryServiceImpl.class);

    private final AccountRepository accountRepository;
    private final AccountUserRepository accountUserRepository;
    private final AccountMapper accountMapper;
    private final LoggingService loggingService;

    @Override
    public List<AccountListResponse> getAccounts(UUID organizationId, AccountQueryRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AccountServiceLogConstant.LISTING_ACCOUNTS, organizationId, request);

        Sort sort = Sort.by(AccountConstant.FIELD_ACCOUNT_EMAIL)
                .and(Sort.by(AccountConstant.FIELD_ACCOUNT_ORGANIZATION_NAME))
                .and(Sort.by(CommonConstant.ID));
        List<Account> accounts = accountRepository.findAll(AccountSpecification.filterBy(organizationId, request), sort);

        // The users of the whole list come in one query instead of one per account.
        List<UUID> accountIds = accounts.stream().map(Account::getId).toList();
        Map<UUID, List<AccountUser>> usersByAccount = linksByAccount(organizationId, accountIds);
        // The mapper reads the machine counts and the usage of the whole list, one query each.
        return accountMapper.toListResponses(accounts, usersByAccount);
    }

    @Override
    public AccountDetailResponse getAccount(UUID organizationId, UUID accountId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AccountServiceLogConstant.READING_ACCOUNT, accountId, organizationId);
        // Looked up within the organization, so an account of another organization answers the
        // same 404 as an unknown id.
        Account account = accountRepository.findByIdAndOrganizationId(accountId, organizationId).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AccountServiceLogConstant.ACCOUNT_NOT_FOUND, accountId, organizationId);
            return new NotFoundException(ExceptionDomainSkillsError.NOT_RESOURCE_FOUND,
                    Map.of(AccountConstant.FIELD_ACCOUNT_ID, accountId.toString()));
        });
        // The users of the account, in the order the account page shows them.
        List<AccountUser> users = linksByAccount(organizationId, List.of(accountId)).getOrDefault(accountId, List.of());
        // The mapper reads the account's machine counts and usage.
        return accountMapper.toDetailResponse(account, users);
    }

    @Override
    public Map<UUID, List<AccountUser>> getUserAccounts(UUID organizationId, Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        // Grouped into an insertion-ordered map with list values, so each user keeps the
        // repository's account order.
        return accountUserRepository
                .findByOrganizationIdAndUser_IdInOrderByAccount_AccountEmailAscAccount_AccountOrganizationNameAsc(
                        organizationId, userIds)
                .stream()
                .collect(Collectors.groupingBy(link -> link.getUser().getId(), LinkedHashMap::new,
                        Collectors.toList()));
    }

    /**
     * Loads the user links of the accounts with the user, grouped per account in display-name
     * order. The platform user has no stored display name, so the order is built here from the
     * same name every response shows.
     */
    private Map<UUID, List<AccountUser>> linksByAccount(UUID organizationId, List<UUID> accountIds) {
        if (accountIds.isEmpty()) {
            return Map.of();
        }
        return accountUserRepository
                .findByOrganizationIdAndAccount_IdIn(organizationId, accountIds)
                .stream()
                .sorted(Comparator.comparing((AccountUser link) -> UserDisplayNameHelper.displayNameOf(link.getUser()))
                        .thenComparing(link -> link.getUser().getId()))
                .collect(Collectors.groupingBy(link -> link.getAccount().getId(), LinkedHashMap::new,
                        Collectors.toList()));
    }

    @Override
    public Optional<Account> findEntityById(UUID organizationId, UUID accountId) {
        // Looked up within the organization, so an account of another organization is not found.
        return accountRepository.findByIdAndOrganizationId(accountId, organizationId);
    }

    @Override
    public List<Account> findEntitiesByEmails(UUID organizationId, Collection<String> accountEmails) {
        // Only Claude accounts are recorded from sessions, so only they can match one.
        return findClaudeAccountsByEmails(organizationId, accountEmails);
    }

    /** The Claude accounts of the organization with one of the emails; an empty list asks nothing. */
    private List<Account> findClaudeAccountsByEmails(UUID organizationId, Collection<String> accountEmails) {
        // Without an email no account can match, so the database is not asked.
        if (accountEmails.isEmpty()) {
            return List.of();
        }
        return accountRepository.findByOrganizationIdAndProviderAndAccountEmailIn(organizationId,
                AccountProvider.CLAUDE, accountEmails);
    }
}
