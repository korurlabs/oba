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
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.apps.skills.lesson.enums.LessonEvidenceKind;
import com.korur.oba.apps.skills.lesson.enums.LessonEvidenceSource;

/**
 * One event behind a {@link Lesson}: the one that led to it, or a later one the lesson would have
 * prevented. Reviewers read the excerpt as plain text and follow the url to the event; sessions never
 * receive either. Evidence is never changed after it is recorded and goes with its lesson. The lesson
 * and the user are plain ids.
 */
@Entity
@Table(name = "lesson_evidence", schema = "skills")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class LessonEvidence extends BaseEntity {

    @Column(name = "lesson_id", nullable = false, updatable = false)
    private UUID lessonId;

    // The user of the machine token that sent the evidence.
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "kind", nullable = false, updatable = false)
    private LessonEvidenceKind kind;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "source", nullable = false, updatable = false)
    private LessonEvidenceSource source;

    @Column(name = "url", length = 500, nullable = false, updatable = false)
    private String url;

    @Column(name = "excerpt", columnDefinition = "TEXT", nullable = false, updatable = false)
    private String excerpt;

    // Text and not a foreign key, for the reason given on Lesson.
    @Column(name = "claude_session_id", length = 100, updatable = false)
    private String claudeSessionId;
}
