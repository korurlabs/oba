package com.korur.oba.apps.mail.entity;

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * An account on the mail server that Oba opened for a user. It says whose the account is after the user's address
 * changed, and holds nothing of the mail in it. It is in the schema connect, because it is Oba's side of an account in
 * another system, like the other tables there; Mail keeps nothing of its own in Oba and has no schema.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Entity
@Table(name = "mail_accounts", schema = "connect")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class MailAccount extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Domain of the mailbox, in lower case.
     */
    @Column(name = "mail_domain", length = 253, nullable = false, updatable = false)
    private String mailDomain;

    /**
     * The mail server's own id of the account.
     */
    @Column(name = "account_id", length = 64, nullable = false, updatable = false)
    private String accountId;

    // -------------Ownership-----------//

    /**
     * User the account was opened for; null once that user's row is gone, and the account then stays taken.
     */
    @Column(name = "user_id", nullable = true, updatable = false)
    private UUID userId;
}
