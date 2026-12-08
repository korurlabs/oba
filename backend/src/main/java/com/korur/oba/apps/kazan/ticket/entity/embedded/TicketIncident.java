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

// 4. Internal

/**
 * What an incident ticket that an external monitoring source opened carries. Null on every other ticket:
 * Hibernate loads an embedded value whose columns are all null as null.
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
}
