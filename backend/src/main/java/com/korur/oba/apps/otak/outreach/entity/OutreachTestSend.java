package com.korur.oba.apps.otak.outreach.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity representing one test send of a MAIL outreach, a row of otak.outreach_test_sends: the
 * mail as it stood (subject, plain-text body, names of the attached files) went to an internal
 * address from a chosen mail sender, while the outreach itself stayed as it was.
 *
 * The row is the record of what a rehearsal looked like, so every column is set once and never
 * updated. It has no organization of its own: every read and write goes through an outreach
 * already checked in the organization. The database deletes the test sends with their outreach
 * and clears mailSenderId when the sender is deleted; mailSenderAddress keeps the address.
 *
 * Only the names of the attachments are kept, in upload order and without the signature's
 * inline pictures: the files stay on the outreach's mail, and copying them for every rehearsal
 * would double the stored bytes.
 *
 * @see com.korur.oba.apps.otak.outreach.repository.OutreachTestSendRepository
 */
@Entity
@Table(name = "outreach_test_sends", schema = "otak")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class OutreachTestSend extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Outreach the test was sent for.
     */
    @Column(name = "outreach_id", nullable = false, updatable = false)
    private UUID outreachId;

    /**
     * Mail sender the test went out from; null once that sender is deleted.
     */
    @Column(name = "mail_sender_id", nullable = true, updatable = false)
    private UUID mailSenderId;

    /**
     * Address the test went out from, kept after the sender is deleted; null only when the
     * sender was already gone when the record was made.
     */
    @Column(name = "mail_sender_address", length = 254, nullable = true, updatable = false)
    private String mailSenderAddress;

    /**
     * Internal address the test went to.
     */
    @Column(name = "sent_to", length = 254, nullable = false, updatable = false)
    private String sentTo;

    /**
     * Moment the test went out.
     */
    @Column(name = "sent_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false, updatable = false)
    private Instant sentAt;

    /**
     * Subject of the mail as it was sent.
     */
    @Column(name = "subject", length = 255, nullable = false, updatable = false)
    private String subject;

    /**
     * Plain-text body of the mail as it was sent, before the signature was added.
     */
    @Column(name = "body", columnDefinition = "TEXT", nullable = false, updatable = false)
    private String body;

    /**
     * Names of the attached files, in upload order; the signature's inline pictures excluded.
     */
    @Builder.Default
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "attachment_names", columnDefinition = "jsonb", nullable = false, updatable = false)
    private List<String> attachmentNames = new ArrayList<>();
}
