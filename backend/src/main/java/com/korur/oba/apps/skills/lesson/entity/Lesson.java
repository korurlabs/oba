package com.korur.oba.apps.skills.lesson.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.apps.skills.lesson.enums.LessonStatus;

/**
 * A short markdown note that later sessions of an organization, or of one repository, read: the
 * title states the rule and the body says what went wrong and the correct approach. Only an
 * {@link LessonStatus#APPROVED} lesson reaches sessions; the status and the last decision on it are
 * kept on the lesson itself, and its {@link LessonEvidence} says why it exists and how often it was
 * needed again. A lesson is edited in place and deleted for good; updatedAt is its only change trace.
 *
 * The organization, repository and user are plain id columns, so the lesson domain loads no
 * entity of another domain.
 */
@Entity
@Table(name = "lessons", schema = "skills")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class Lesson extends BaseEntity {

    @Column(name = "title", length = 300, nullable = false)
    private String title;

    @Column(name = "body", columnDefinition = "TEXT", nullable = false)
    private String body;

    // The Claude Code session that recorded the lesson. Text and not a foreign key, because a
    // lesson can arrive before the first batch of its session reaches Skills.
    @Column(name = "claude_session_id", length = 100, updatable = false)
    private String claudeSessionId;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Null means the lesson applies to the whole organization.
    @Column(name = "repository_id")
    private UUID repositoryId;

    // The author: the member who wrote the lesson, or the user of the machine token that added it.
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    // No default here: each writer states the status it means, so a path that forgets it fails on the
    // NOT NULL column instead of delivering a lesson nobody approved.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private LessonStatus status;

    // The reviewer of the decision that set the current status; null while nobody decided.
    @Column(name = "decided_by_user_id")
    private UUID decidedByUserId;

    // Recurrences recorded after this moment count towards the lesson, so a new approval restarts the count.
    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decision_reason", length = 500)
    private String decisionReason;
}
