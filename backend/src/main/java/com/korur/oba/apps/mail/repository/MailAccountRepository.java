package com.korur.oba.apps.mail.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.entity.MailAccount;

/**
 * Reads and writes which accounts on the mail server Oba opened for whom.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Repository
public interface MailAccountRepository extends JpaRepository<MailAccount, UUID> {

    /**
     * Finds the accounts of a user at a mail domain. There is more than one when their address changed.
     *
     * @param userId     the user
     * @param mailDomain the domain of the mailboxes
     * @return their accounts
     */
    List<MailAccount> findAllByUserIdAndMailDomain(UUID userId, String mailDomain);

    /**
     * Finds whose an account is.
     *
     * @param accountId the mail server's id of the account
     * @return the account, or empty when Oba never opened it
     */
    Optional<MailAccount> findByAccountId(String accountId);
}
