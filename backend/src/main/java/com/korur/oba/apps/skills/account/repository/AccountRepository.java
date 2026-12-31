package com.korur.oba.apps.skills.account.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.account.entity.Account;
import com.korur.oba.apps.skills.account.enums.AccountProvider;

@Repository
public interface AccountRepository extends JpaRepository<Account, UUID>, JpaSpecificationExecutor<Account> {

    Optional<Account> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Reads the accounts of one provider in the organization that have one of the emails, in one statement.
     *
     * Bigger picture:
     * Backs {@link com.korur.oba.apps.skills.account.service.AccountQueryService#findEntitiesByEmails}, which the
     * session list uses to name the account every session on a page ran under without one query per session.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @param provider       the provider
     * @param accountEmails  the normalized account emails; not empty
     * @return the accounts, in no particular order
     */
    List<Account> findByOrganizationIdAndProviderAndAccountEmailIn(UUID organizationId, AccountProvider provider,
            Collection<String> accountEmails);
}
