package com.korur.oba.apps.skills.lesson.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.lesson.entity.Lesson;
import com.korur.oba.apps.skills.lesson.enums.LessonStatus;
import com.korur.oba.apps.skills.lesson.repository.LessonRepository;
import com.korur.oba.support.ScratchDatabases;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The lesson schema refuses rows outside the limits the API promises, whatever the application does,
 * and lessons go with their repository and organization but never with their author. A lesson always
 * names its status, and the lessons written before the review existed became APPROVED, which a scratch
 * database migrated from the version before proves (see {@link ScratchDatabases}).
 *
 * The scratch database stays at a version before the schema was renamed to skills, so the SQL run on it
 * names the former schema kaya and its enum types.
 */
class LessonMigrationIT extends AbstractLessonIT {

    private static final String BEFORE_REVIEW = "1.2.174";
    private static final String REVIEW = "1.2.175";

    @Autowired
    private LessonRepository lessonRepository;
    @Autowired
    private DataSourceProperties dataSourceProperties;

    private Lesson.LessonBuilder<?, ?> lesson(Fixture fixture, String title, String body) {
        return Lesson.builder()
                .title(title)
                .body(body)
                .organizationId(fixture.tenant().organization().getId())
                .userId(fixture.ada().user().getId())
                .status(LessonStatus.APPROVED);
    }

    private long lessonCount(Fixture fixture) {
        return count("SELECT count(*) FROM skills.lessons WHERE organization_id = ?", fixture.tenant().organization().getId());
    }

    @Test
    void saveLesson_limitsExactlyMet_isAccepted() throws Exception {
        Fixture fixture = newFixture();
        Lesson edge = lesson(fixture, "t".repeat(300), "b".repeat(4000)).repositoryId(UUID.fromString(fixture.repositoryId())).build();

        Lesson saved = lessonRepository.saveAndFlush(edge);

        assertEquals(300, saved.getTitle().length());
        assertEquals(1L, lessonCount(fixture));
    }

    @Test
    void saveLesson_emptyTitle_isRejected() throws Exception {
        Fixture fixture = newFixture();

        assertThrows(DataIntegrityViolationException.class,
                () -> lessonRepository.saveAndFlush(lesson(fixture, "", "body").build()));
    }

    @Test
    void saveLesson_titleOver300_isRejected() throws Exception {
        Fixture fixture = newFixture();

        assertThrows(DataIntegrityViolationException.class,
                () -> lessonRepository.saveAndFlush(lesson(fixture, "t".repeat(301), "body").build()));
    }

    @Test
    void saveLesson_emptyBody_isRejected() throws Exception {
        Fixture fixture = newFixture();

        assertThrows(DataIntegrityViolationException.class,
                () -> lessonRepository.saveAndFlush(lesson(fixture, "title", "").build()));
    }

    @Test
    void saveLesson_bodyOver4000_isRejected() throws Exception {
        Fixture fixture = newFixture();

        assertThrows(DataIntegrityViolationException.class,
                () -> lessonRepository.saveAndFlush(lesson(fixture, "title", "b".repeat(4001)).build()));
    }

    @Test
    void saveLesson_unknownRepository_isRejected() throws Exception {
        Fixture fixture = newFixture();

        assertThrows(DataIntegrityViolationException.class, () -> lessonRepository
                .saveAndFlush(lesson(fixture, "title", "body").repositoryId(UUID.randomUUID()).build()));
    }

    @Test
    void deleteRepository_withLessons_cascadesToTheirLessonsOnly() throws Exception {
        Fixture fixture = newFixture();
        UUID repositoryId = UUID.fromString(fixture.repositoryId());
        lessonRepository.saveAndFlush(lesson(fixture, "repo lesson", "body").repositoryId(repositoryId).build());
        lessonRepository.saveAndFlush(lesson(fixture, "wide lesson", "body").build());

        jdbcTemplate.update("DELETE FROM skills.sessions WHERE repository_id = ?", repositoryId);
        jdbcTemplate.update("DELETE FROM skills.repositories WHERE id = ?", repositoryId);

        assertEquals(1L, lessonCount(fixture));
        assertEquals(1L, count("SELECT count(*) FROM skills.lessons WHERE organization_id = ? AND repository_id IS NULL",
                fixture.tenant().organization().getId()));
    }

    @Test
    void deleteUser_whoAuthoredALesson_isRefused() throws Exception {
        Fixture fixture = newFixture();
        lessonRepository.saveAndFlush(lesson(fixture, "title", "body").build());

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate
                .update("DELETE FROM shrine.users WHERE id = ?", fixture.ada().user().getId()));
        assertEquals(1L, lessonCount(fixture));
    }

    @Test
    void insertLesson_withoutStatus_isRejected() throws Exception {
        Fixture fixture = newFixture();

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO skills.lessons (title, body, organization_id, user_id) VALUES ('title', 'body', ?, ?)",
                fixture.tenant().organization().getId(), fixture.ada().user().getId()));
        assertEquals(0L, lessonCount(fixture));
    }

    @Test
    void migrate_lessonsWrittenBeforeTheReview_becomeApprovedWithoutADecision() throws Exception {
        try (ScratchDatabases databases = ScratchDatabases.migratedTo(dataSourceProperties, BEFORE_REVIEW)) {
            String scratchName = databases.createCopy();
            try {
                JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
                        databases.urlOf(scratchName), databases.username(), databases.password()));
                UUID organization = UUID.randomUUID();
                UUID user = UUID.randomUUID();
                jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                        organization, "org " + organization);
                jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", user, user + "@example.test");
                jdbc.update("INSERT INTO kaya.lessons (title, body, organization_id, user_id) VALUES (?, ?, ?, ?)",
                        "Old rule", "Body", organization, user);

                databases.migrate(scratchName, REVIEW);

                assertEquals(1L, jdbc.queryForObject("""
                        SELECT count(*) FROM kaya.lessons
                        WHERE status = 'APPROVED' AND decided_by_user_id IS NULL AND decided_at IS NULL
                          AND decision_reason IS NULL
                        """, Long.class));
            } finally {
                databases.drop(scratchName);
            }
        }
    }
}
