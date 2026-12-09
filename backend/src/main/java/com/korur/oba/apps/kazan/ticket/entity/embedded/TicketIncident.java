package com.korur.oba.apps.kazan.ticket.entity.embedded;

// 1. Framework-level
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

// 2. Third-party
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * What an incident ticket carries: the key of the monitoring source that opened it, the playbook it is worked
 * by, and the review that documents its cause before it closes. Null on a ticket that holds none of them: Hibernate loads an embedded
 * value whose columns are all null as null.
 */
@Embeddable
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TicketIncident {

    /**
     * The key the monitoring source gives the incident, used to find the incident's open ticket, so a repeated
     * report leaves the board alone.
     */
    @Column(name = "incident_key", length = 64, nullable = true)
    private String incidentKey;

    /**
     * The root cause analysis: what caused the incident and why it happened. An incident moves to DONE only
     * with this text written, so every closed incident documents its cause.
     */
    @Column(name = "rca", columnDefinition = "TEXT", nullable = true)
    private String rca;

    /**
     * The lessons learned: what the team changes so the incident does not happen again. Required with the root
     * cause analysis before an incident moves to DONE.
     */
    @Column(name = "lessons_learned", columnDefinition = "TEXT", nullable = true)
    private String lessonsLearned;

    /**
     * The playbook the incident is worked by: the scenario whose runbooks the assigned agent weighs against the
     * alert. A live playbook of the ticket's organization when it is set, and only on an INCIDENT ticket, which
     * the tickets table checks too. A plain id, so loading a ticket adds no join.
     */
    @Column(name = "incident_playbook_id", nullable = true)
    private UUID playbookId;
}
