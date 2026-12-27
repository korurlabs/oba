package com.korur.oba.apps.kaya.duty.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.time.LocalTime;

// 4. Internal
import com.korur.oba.apps.kaya.duty.enums.DutyScheduleType;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * Holds one repeating moment at which a {@link Duty} is due, a row of kaya.duty_schedules.
 *
 * Bigger picture:
 * Check constraints tie the day fields to the type, so a schedule always names exactly the day its type needs.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Entity
@Table(name = "duty_schedules", schema = "kaya")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DutySchedule extends BaseEntity {

    // -------------Atts-----------//

    // Time of day on the wall clock of the business zone, not an instant.
    @Column(name = "local_time", nullable = false)
    private LocalTime localTime;

    // Day of the week, 1 Monday to 7 Sunday; set only for a WEEKLY schedule.
    @Column(name = "weekday", nullable = true)
    private Integer weekday;

    // Day of the month, 1 to 31; set only for a MONTHLY schedule.
    @Column(name = "day_of_month", nullable = true)
    private Integer dayOfMonth;

    // -------------Enums-----------//

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "type", nullable = false)
    private DutyScheduleType type;

    // -------------Relations-----------//

    // Duty the schedule belongs to. No cascade, because the duty owns its schedules.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "duty_id", nullable = false, updatable = false)
    private Duty duty;
}
