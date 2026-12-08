package com.korur.oba.apps.kazan.ticket.entity.embedded;

// 1. Framework-level
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

// 2. Third-party
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;

/**
 * What makes a ticket a drill: the kind of exercise, the playbook it follows, how often it repeats and the drill
 * ticket it follows up. Null on every ticket that is not of type DRILL: Hibernate loads an embedded value whose
 * columns are all null as null, and the checks on the tickets table keep the drill type and the playbook set
 * exactly on a DRILL ticket, and the interval and the previous ticket empty on any other.
 *
 * The playbook and the previous ticket are plain ids, not relations, so loading a ticket adds no join. The due
 * date, the board, the assignees and the reviewers of a drill are the ticket's own.
 */
@Embeddable
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TicketDrill {

    /**
     * The kind of exercise, shown in the drill register.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "drill_type", nullable = true)
    private TicketDrillType type;

    /**
     * The playbook whose steps the drill performs; a live playbook of the ticket's organization when it is set.
     */
    @Column(name = "drill_playbook_id", nullable = true)
    private UUID playbookId;

    /**
     * Months from the completion of this drill to the due date of the next one, 1 to 36; null for a one-off
     * drill, which opens no next ticket.
     */
    @Column(name = "drill_interval_months", nullable = true)
    private Integer intervalMonths;

    /**
     * The drill ticket whose completion opened this one; null on the first ticket of a series. Set only when
     * the next drill ticket is opened, so the chain of tickets stays the drill's history.
     */
    @Column(name = "drill_previous_ticket_id", nullable = true, updatable = false)
    private UUID previousTicketId;
}
