package com.korur.oba.apps.skills.lesson.integration;

// 1. Framework-level
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.skills.delivery.helper.DeliveryEtagHelper;
import com.korur.oba.apps.skills.lesson.constant.LessonConstant;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LessonDeliveryIT extends AbstractLessonIT {

    private static final String DELIVERY = "/skills/delivery/lessons";
    private static final String ERROR_CODE = "$.error.code";
    private static final String REMOTE_URL = "remoteUrl";
    private static final String PAGE = "page";
    private static final String AMOUNT = "amount";
    private static final String ETAG = "etag";
    private static final String LESSONS_CHANGED = "SKL_VAL_017";
    private static final String PAGED_ETAG = "\"v2-[0-9a-f]{64}\"";
    private static final String UNPAGED_ETAG = "\"v2u-[0-9a-f]{64}\"";

    /** The ETag of a request without page, as the CLIs released before paging send it. */
    private String unpagedEtagOf(Fixture fixture, String token) throws Exception {
        MvcResult result = machine(token, get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                .andExpect(status().isOk())
                .andReturn();
        String etag = result.getResponse().getHeader(HttpHeaders.ETAG);
        assertTrue(etag != null && etag.matches(UNPAGED_ETAG), "ETag is quoted and of the unpaged form: " + etag);
        return etag;
    }

    /** The ETag of page 1, as a CLI that reads every page receives it. */
    private static String pagedEtagOf(MvcResult page) {
        String etag = page.getResponse().getHeader(HttpHeaders.ETAG);
        assertTrue(etag != null && etag.matches(PAGED_ETAG), "ETag is quoted and of the paged form: " + etag);
        return etag;
    }

    /**
     * The ETag the server answered before its ETag took the v2 form, as a CLI may still hold it: the
     * SHA-256 of every applicable lesson's id and updatedAt, sorted, one per line, without a prefix.
     */
    private String earlierFormEtagOf(Fixture fixture) {
        List<String> lines = jdbcTemplate.query("""
                SELECT id, updated_at FROM skills.lessons
                WHERE organization_id = ? AND (repository_id = ?::uuid OR repository_id IS NULL)
                """, (row, number) -> row.getObject("id", UUID.class) + ":"
                        + row.getObject("updated_at", Timestamp.class).toInstant(),
                fixture.tenant().organization().getId(), fixture.repositoryId());
        return "\"" + DeliveryEtagHelper.sha256Hex(lines.stream().sorted().collect(Collectors.joining("\n"))) + "\"";
    }

    private long rows(String lessonId) {
        return count("SELECT count(*) FROM skills.lessons WHERE id = ?::uuid", lessonId);
    }

    /**
     * Inserts APPROVED organization-wide lessons titled "bulk 1" to "bulk n", created minutesApart
     * minutes apart, so 0 gives them all one creation time.
     */
    private void insertBulk(Fixture fixture, int lessons, int minutesApart) {
        jdbcTemplate.update("""
                INSERT INTO skills.lessons (title, body, organization_id, user_id, status, created_at, updated_at)
                SELECT 'bulk ' || n, 'body', ?, ?, 'APPROVED'::lesson_lesson_status_enum,
                       TIMESTAMPTZ '2026-09-01' + n * ?::int * INTERVAL '1 minute', TIMESTAMPTZ '2026-09-01'
                FROM generate_series(1, ?::int) AS n
                """, fixture.tenant().organization().getId(), fixture.ada().user().getId(), minutesApart, lessons);
    }

    private static MockHttpServletRequestBuilder pageOf(Fixture fixture, int page, String etag) {
        MockHttpServletRequestBuilder request = get(DELIVERY).param(REMOTE_URL, fixture.remote())
                .param(PAGE, String.valueOf(page));
        return etag == null ? request : request.param(ETAG, etag);
    }

    private MvcResult okPage(Fixture fixture, MockHttpServletRequestBuilder request) throws Exception {
        return machine(fixture.adaMachine().token(), request).andExpect(status().isOk()).andReturn();
    }

    private static List<String> idsOf(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].id");
    }

    /** POST /delivery/lessons/{lessonId}/evidence with the given token: a recurrence seen in a review. */
    private ResultActions recur(String token, String lessonId, String url) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("source", "PR_REVIEW");
        body.put("url", url);
        body.put("excerpt", "Run the migration before you change the entity.");
        return machine(token, post(DELIVERY + "/" + lessonId + "/evidence").contentType(MediaType.APPLICATION_JSON)
                .content(json(body)));
    }

    @Nested
    class AddFromCheckout {

        @Test
        void addLesson_withoutRepoWide_belongsToTheCheckoutsRepository() throws Exception {
            Fixture fixture = newFixture();

            MvcResult result = addFromCheckout(fixture.adaMachine().token(), checkoutLesson(fixture.remote(), "Scoped", false))
                    .andExpect(status().isCreated())
                    .andReturn();
            String id = read(result, "$.data.id");
            assertTrue(read(result, "$.data.url").endsWith("/lessons/" + id));

            assertEquals(1L, count("SELECT count(*) FROM skills.lessons WHERE id = ?::uuid AND repository_id = ?::uuid AND user_id = ?",
                    id, fixture.repositoryId(), fixture.ada().user().getId()));
        }

        @Test
        void addLesson_repoWide_belongsToTheOrganizationWithoutResolvingTheRemote() throws Exception {
            Fixture fixture = newFixture();

            MvcResult result = addFromCheckout(fixture.adaMachine().token(),
                    checkoutLesson("git@github.com:senseylabs/never-seen.git", "Wide", true))
                    .andExpect(status().isCreated())
                    .andReturn();

            assertEquals(1L, count("SELECT count(*) FROM skills.lessons WHERE id = ?::uuid AND repository_id IS NULL",
                    read(result, "$.data.id")));
        }

        @Test
        void addLesson_repoWideOmitted_returns422NamingTheFieldAndStoresNothing() throws Exception {
            Fixture fixture = newFixture();
            Map<String, Object> body = checkoutLesson(fixture.remote(), "Unscoped", false);
            body.remove("repoWide");

            addFromCheckout(fixture.adaMachine().token(), body)
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.repoWide").exists());

            assertEquals(0L, count("SELECT count(*) FROM skills.lessons WHERE title = ?", "Unscoped"));
        }

        @Test
        void addLesson_withClaudeSessionId_storesIt() throws Exception {
            Fixture fixture = newFixture();
            String session = sessionId();
            Map<String, Object> body = checkoutLesson(fixture.remote(), "Linked", false);
            body.put("claudeSessionId", session);

            MvcResult result = addFromCheckout(fixture.adaMachine().token(), body)
                    .andExpect(status().isCreated())
                    .andReturn();

            assertEquals(1L, count("SELECT count(*) FROM skills.lessons WHERE id = ?::uuid AND claude_session_id = ?",
                    read(result, "$.data.id"), session));
        }

        @Test
        void addLesson_unknownRemote_returns404() throws Exception {
            Fixture fixture = newFixture();

            addFromCheckout(fixture.adaMachine().token(),
                    checkoutLesson("git@github.com:senseylabs/never-seen.git", "Scoped", false))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath(ERROR_CODE).value("SKL_NF_001"));
        }

        @Test
        void addLesson_archivedRepository_returns422ButRepoWideStillWorks() throws Exception {
            Fixture fixture = newFixture();
            jdbcTemplate.update("UPDATE skills.repositories SET status = 'ARCHIVED'::repository_repository_status_enum WHERE id = ?::uuid",
                    fixture.repositoryId());

            addFromCheckout(fixture.adaMachine().token(), checkoutLesson(fixture.remote(), "Scoped", false))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath(ERROR_CODE).value("SKL_VAL_002"));
            addFromCheckout(fixture.adaMachine().token(), checkoutLesson(fixture.remote(), "Wide", true))
                    .andExpect(status().isCreated());
        }

        @Test
        void addLesson_invalidFields_return422() throws Exception {
            Fixture fixture = newFixture();
            Map<String, Object> longTitle = checkoutLesson(fixture.remote(), "t".repeat(301), false);
            Map<String, Object> badSession = checkoutLesson(fixture.remote(), "Title", false);
            badSession.put("claudeSessionId", "not a session id");
            Map<String, Object> noRemote = checkoutLesson(fixture.remote(), "Title", false);
            noRemote.remove(REMOTE_URL);
            Map<String, Object> partEvidence = checkoutLesson(fixture.remote(), "Title", false);
            partEvidence.put("source", "PR_REVIEW");

            addFromCheckout(fixture.adaMachine().token(), longTitle)
                    .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath(ERROR_CODE).value("GEN_VAL_001"));
            addFromCheckout(fixture.adaMachine().token(), badSession)
                    .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath(ERROR_CODE).value("GEN_VAL_001"));
            addFromCheckout(fixture.adaMachine().token(), noRemote)
                    .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath(ERROR_CODE).value("GEN_VAL_001"));
            addFromCheckout(fixture.adaMachine().token(), partEvidence)
                    .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath(ERROR_CODE).value("GEN_VAL_001"));
        }

        @Test
        void addLesson_malformedBody_returns400() throws Exception {
            Fixture fixture = newFixture();

            machine(fixture.adaMachine().token(), post(DELIVERY).contentType(MediaType.APPLICATION_JSON).content("{"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    class ListForCheckout {

        @Test
        void getLessons_returnsRepositoryAndOrganizationWideOnlyWithoutBodies() throws Exception {
            Fixture fixture = newFixture();
            String otherRepository = secondRepository(fixture, remote());
            insertLesson(fixture, fixture.ada(), "scoped", fixture.repositoryId(), "2026-10-02T00:00:00Z", "2026-10-02T00:00:00Z");
            insertLesson(fixture, fixture.ada(), "wide", null, "2026-10-03T00:00:00Z", "2026-10-03T00:00:00Z");
            insertLesson(fixture, fixture.ada(), "elsewhere", otherRepository, "2026-10-04T00:00:00Z", "2026-10-04T00:00:00Z");

            machine(fixture.boMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(2))
                    .andExpect(jsonPath("$.data[0].title").value("wide"))
                    .andExpect(jsonPath("$.data[0].repository").doesNotExist())
                    .andExpect(jsonPath("$.data[1].title").value("scoped"))
                    .andExpect(jsonPath("$.data[1].repository").value("scratch"))
                    .andExpect(content().string(not(containsString("\"body\""))));
        }

        @Test
        void getLessons_noLessons_returnsEmptyListWithAnEtag() throws Exception {
            Fixture fixture = newFixture();

            machine(fixture.adaMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().exists(HttpHeaders.ETAG));
        }

        @Test
        void getLessons_matchingIfNoneMatch_returns304WithoutBody() throws Exception {
            Fixture fixture = newFixture();
            createLesson(fixture, fixture.adminJwt(), "One", fixture.repositoryId());
            String etag = unpagedEtagOf(fixture, fixture.adaMachine().token());

            machine(fixture.adaMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote())
                    .header(HttpHeaders.IF_NONE_MATCH, etag))
                    .andExpect(status().isNotModified())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string(HttpHeaders.ETAG, etag))
                    .andExpect(content().string(""));
            machine(fixture.adaMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote())
                    .header(HttpHeaders.IF_NONE_MATCH, "\"stale\""))
                    .andExpect(status().isOk());
        }

        @Test
        void getLessons_ifNoneMatchOfTheEarlierEtagForm_returnsTheLessonsAndTheNewForm() throws Exception {
            Fixture fixture = newFixture();
            insertBulk(fixture, 3, 1);
            createLesson(fixture, fixture.adminJwt(), "scoped", fixture.repositoryId());
            String earlier = earlierFormEtagOf(fixture);
            String token = fixture.adaMachine().token();

            // An older CLI asks without paging, a paging CLI with page 1: both read the lessons again.
            MvcResult unpaged = machine(token, get(DELIVERY).param(REMOTE_URL, fixture.remote())
                    .header(HttpHeaders.IF_NONE_MATCH, earlier))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(4))
                    .andReturn();
            machine(token, pageOf(fixture, 1, null).param(AMOUNT, "100").header(HttpHeaders.IF_NONE_MATCH, earlier))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(4));

            String current = unpaged.getResponse().getHeader(HttpHeaders.ETAG);
            assertNotEquals(earlier, current);
            assertEquals(current, unpagedEtagOf(fixture, token));
            machine(token, get(DELIVERY).param(REMOTE_URL, fixture.remote()).header(HttpHeaders.IF_NONE_MATCH, current))
                    .andExpect(status().isNotModified());
        }

        @Test
        void getLessons_addEditAndDelete_eachChangeTheEtag() throws Exception {
            Fixture fixture = newFixture();
            String token = fixture.adaMachine().token();
            String initial = unpagedEtagOf(fixture, token);

            String id = createLesson(fixture, fixture.adminJwt(), "One", fixture.repositoryId());
            String afterAdd = unpagedEtagOf(fixture, token);
            mockMvc.perform(in(fixture.tenant(), put("/skills/lessons/" + id), fixture.adminJwt(),
                    lessonBody("One edited", "Body.", fixture.repositoryId()))).andExpect(status().isOk());
            String afterEdit = unpagedEtagOf(fixture, token);
            mockMvc.perform(in(fixture.tenant(), delete("/skills/lessons/" + id), fixture.adminJwt(), null))
                    .andExpect(status().isOk());
            String afterDelete = unpagedEtagOf(fixture, token);

            assertNotEquals(initial, afterAdd);
            assertNotEquals(afterAdd, afterEdit);
            assertNotEquals(afterEdit, afterDelete);
            assertEquals(initial, afterDelete);
        }

        @Test
        void getLessons_lessonOfAnotherRepository_doesNotMoveTheEtag() throws Exception {
            Fixture fixture = newFixture();
            String elsewhere = secondRepository(fixture, remote());
            String before = unpagedEtagOf(fixture, fixture.adaMachine().token());

            createLesson(fixture, fixture.adminJwt(), "Elsewhere", elsewhere);

            assertEquals(before, unpagedEtagOf(fixture, fixture.adaMachine().token()));
        }

        @Test
        void getLessons_withoutPaging_returnsTheNewest100AndStillTracksEveryLesson() throws Exception {
            Fixture fixture = newFixture();
            insertBulk(fixture, 105, 1);
            String token = fixture.adaMachine().token();
            String before = unpagedEtagOf(fixture, token);

            // The request of the CLIs released before paging: remoteUrl only, data read as a list.
            machine(token, get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.length()").value(100))
                    .andExpect(jsonPath("$.data[0].title").value("bulk 105"))
                    .andExpect(jsonPath("$.data[99].title").value("bulk 6"))
                    .andExpect(jsonPath("$.pagination.totalElements").value(105))
                    .andExpect(jsonPath("$.pagination.last").value(false));
            machine(token, get(DELIVERY).param(REMOTE_URL, fixture.remote()).header(HttpHeaders.IF_NONE_MATCH, before))
                    .andExpect(status().isNotModified());

            jdbcTemplate.update("UPDATE skills.lessons SET updated_at = TIMESTAMPTZ '2026-09-02' "
                    + "WHERE organization_id = ? AND title = 'bulk 1'", fixture.tenant().organization().getId());

            assertNotEquals(before, unpagedEtagOf(fixture, token));
        }

        @Test
        void getLessons_since_marksOnlyLaterLessonsAsChanged() throws Exception {
            Fixture fixture = newFixture();
            insertLesson(fixture, fixture.ada(), "old", null, "2026-10-01T00:00:00Z", "2026-10-01T00:00:00Z");
            insertLesson(fixture, fixture.ada(), "new", null, "2026-10-02T00:00:00Z", "2026-10-20T00:00:00Z");

            machine(fixture.adaMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote())
                    .param("since", "2026-10-10T00:00:00Z"))
                    .andExpect(jsonPath("$.data[0].title").value("new"))
                    .andExpect(jsonPath("$.data[0].changed").value(true))
                    .andExpect(jsonPath("$.data[1].title").value("old"))
                    .andExpect(jsonPath("$.data[1].changed").value(false));
            machine(fixture.adaMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .andExpect(jsonPath("$.data[0].changed").value(false))
                    .andExpect(jsonPath("$.data[1].changed").value(false));
        }

        @Test
        void getLessons_invalidSinceOrMissingRemote_return422() throws Exception {
            Fixture fixture = newFixture();

            machine(fixture.adaMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote()).param("since", "yesterday"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath(ERROR_CODE).value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.since").exists());
            machine(fixture.adaMachine().token(), get(DELIVERY))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath(ERROR_CODE).value("GEN_VAL_001"));
        }

        @Test
        void getLessons_unknownOrUnreadableRemote_returnsOrganizationWideOnly() throws Exception {
            Fixture fixture = newFixture();
            insertLesson(fixture, fixture.ada(), "scoped", fixture.repositoryId(), "2026-10-02T00:00:00Z", "2026-10-02T00:00:00Z");
            insertLesson(fixture, fixture.ada(), "wide", null, "2026-10-03T00:00:00Z", "2026-10-03T00:00:00Z");

            machine(fixture.adaMachine().token(), get(DELIVERY).param(REMOTE_URL, "git@github.com:senseylabs/never-seen.git"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].title").value("wide"));
            machine(fixture.adaMachine().token(), get(DELIVERY).param(REMOTE_URL, "not a remote"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].title").value("wide"));
        }

        @Test
        void getLessons_archivedRepository_returns422() throws Exception {
            Fixture fixture = newFixture();
            jdbcTemplate.update("UPDATE skills.repositories SET status = 'ARCHIVED'::repository_repository_status_enum WHERE id = ?::uuid",
                    fixture.repositoryId());

            machine(fixture.adaMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath(ERROR_CODE).value("SKL_VAL_002"));
            machine(fixture.adaMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote()).param("search", "x"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath(ERROR_CODE).value("SKL_VAL_002"));
        }

        @Test
        void getLessons_lessonsOfAnotherOrganization_areNotDelivered() throws Exception {
            Fixture fixture = newFixture();
            Fixture other = newFixture();
            createLesson(other, other.adminJwt(), "Theirs", null);

            machine(fixture.adaMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .andExpect(jsonPath("$.data.length()").value(0));
        }
    }

    @Nested
    class Review {

        private static final String GITHUB_URL = "https://github.com/korurlabs/oba/pull/1#discussion_r1";

        @Test
        void getLessons_proposedLesson_isNotListedCountedInTheEtagSearchedOrShown() throws Exception {
            Fixture fixture = newFixture();
            String token = fixture.adaMachine().token();
            String before = unpagedEtagOf(fixture, token);

            String id = proposeFromCheckout(token, fixture, "Flyway proposal");

            assertEquals(1L, count("SELECT count(*) FROM skills.lessons WHERE id = ?::uuid AND status = 'PROPOSED'", id));
            machine(token, get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .andExpect(jsonPath("$.data.length()").value(0))
                    .andExpect(jsonPath("$.pagination.totalElements").value(0));
            assertEquals(before, unpagedEtagOf(fixture, token));
            machine(token, get(DELIVERY).param(REMOTE_URL, fixture.remote()).param("search", "flyway"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
            machine(token, get(DELIVERY + "/" + id))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath(ERROR_CODE).value("SKL_NF_001"));
        }

        @Test
        void getLessons_approveThenRetire_eachChangeTheEtagAndWhatIsDelivered() throws Exception {
            Fixture fixture = newFixture();
            String token = fixture.adaMachine().token();
            String id = proposeFromCheckout(token, fixture, "Flyway first");
            String proposed = unpagedEtagOf(fixture, token);

            decide(fixture, fixture.ownerJwt(), id, "APPROVE", null).andExpect(status().isOk());
            String approved = unpagedEtagOf(fixture, token);
            machine(token, get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").value(id));
            machine(token, get(DELIVERY + "/" + id)).andExpect(status().isOk());

            decide(fixture, fixture.ownerJwt(), id, "RETIRE", "The pipeline migrates first now").andExpect(status().isOk());
            String retired = unpagedEtagOf(fixture, token);
            machine(token, get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .andExpect(jsonPath("$.data.length()").value(0));
            machine(token, get(DELIVERY + "/" + id)).andExpect(status().isNotFound());

            assertNotEquals(proposed, approved);
            assertNotEquals(approved, retired);
            assertEquals(proposed, retired);
        }

        @Test
        void addEvidence_toAnApprovedLesson_storesARecurrenceCountedUntilTheNextApproval() throws Exception {
            Fixture fixture = newFixture();
            String token = fixture.adaMachine().token();
            Map<String, Object> proposal = checkoutLesson(fixture.remote(), "Flyway first", false);
            proposal.put("source", "CI_FAILURE");
            proposal.put("url", GITHUB_URL);
            proposal.put("excerpt", "The context failed schema validation.");
            String id = read(addFromCheckout(token, proposal).andExpect(status().isCreated()).andReturn(), "$.data.id");
            jdbcTemplate.update("UPDATE skills.repositories SET ticket_url_template = ? WHERE id = ?::uuid",
                    "https://tickets.example.test/browse/{key}", fixture.repositoryId());

            recur(token, id, GITHUB_URL)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath(ERROR_CODE).value("SKL_NF_001"));
            decide(fixture, fixture.ownerJwt(), id, "APPROVE", null).andExpect(status().isOk());
            String first = read(recur(token, id, GITHUB_URL).andExpect(status().isCreated()).andReturn(), "$.data.id");
            recur(fixture.boMachine().token(), id, "https://tickets.example.test/browse/SKL-1")
                    .andExpect(status().isCreated());
            recur(token, id, "https://elsewhere.example.test/pull/1")
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath(ERROR_CODE).value("SKL_VAL_018"));
            recur(token, id, "http://github.com/korurlabs/oba/pull/1")
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath(ERROR_CODE).value("SKL_VAL_018"));
            Fixture other = newFixture();
            recur(other.adaMachine().token(), id, GITHUB_URL).andExpect(status().isNotFound());

            assertEquals(1L, count("SELECT count(*) FROM skills.lesson_evidence WHERE id = ?::uuid AND lesson_id = ?::uuid "
                    + "AND kind = 'RECURRENCE' AND user_id = ?", first, id, fixture.ada().user().getId()));
            assertEquals(3L, count("SELECT count(*) FROM skills.lesson_evidence WHERE lesson_id = ?::uuid", id));
            mockMvc.perform(in(fixture.tenant(), get("/skills/lessons/" + id), fixture.ada().jwt(), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.recurrences").value(2))
                    .andExpect(jsonPath("$.data.evidence.length()").value(3))
                    .andExpect(jsonPath("$.data.evidence[2].kind").value("PROPOSAL"))
                    .andExpect(jsonPath("$.data.evidence[2].source").value("CI_FAILURE"));
            machine(token, get(DELIVERY + "/" + id))
                    .andExpect(jsonPath("$.data.evidence.length()").value(0));

            // Approving it again restarts the count, which only counts evidence after the decision.
            decide(fixture, fixture.ownerJwt(), id, "APPROVE", null)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.recurrences").value(0));
        }

        /** A lesson approved without a decision counts every recurrence on its page and list row until an approval. */
        @Test
        void addEvidence_toALessonApprovedWithoutADecision_countsEveryRecurrenceUntilAnApproval() throws Exception {
            // Arrange: an ADMIN's lesson is APPROVED at once, without a decision.
            Fixture fixture = newFixture();
            String token = fixture.adaMachine().token();
            String id = createLesson(fixture, fixture.adminJwt(), "Flyway first", fixture.repositoryId());
            assertEquals(1L, count("SELECT count(*) FROM skills.lessons WHERE id = ?::uuid AND status = 'APPROVED' "
                    + "AND decided_at IS NULL", id));

            // Act
            recur(token, id, GITHUB_URL).andExpect(status().isCreated());
            recur(fixture.boMachine().token(), id, GITHUB_URL).andExpect(status().isCreated());

            // Assert
            mockMvc.perform(in(fixture.tenant(), get("/skills/lessons/" + id), fixture.ada().jwt(), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.recurrences").value(2));
            mockMvc.perform(in(fixture.tenant(), get("/skills/lessons"), fixture.ada().jwt(), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").value(id))
                    .andExpect(jsonPath("$.data[0].recurrences").value(2));
            // The first decision starts the count, so the recurrences before it no longer count.
            decide(fixture, fixture.ownerJwt(), id, "APPROVE", null)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.recurrences").value(0));
        }

        @Test
        void getLesson_moreThan50Recurrences_showsTheNewest50AndCountsThemAll() throws Exception {
            // Arrange: 55 recurrences, one second apart after the approval, as a busy token would add them.
            Fixture fixture = newFixture();
            String id = createApprovedLesson(fixture, fixture.ada().jwt(), "Flyway first", null);
            jdbcTemplate.update("""
                    INSERT INTO skills.lesson_evidence (lesson_id, user_id, kind, source, url, excerpt, created_at)
                    SELECT l.id, ?, 'RECURRENCE'::lesson_lesson_evidence_kind_enum,
                           'CI_FAILURE'::lesson_lesson_evidence_source_enum,
                           'https://github.com/korurlabs/oba/actions/runs/' || n, 'Failed again ' || n,
                           l.decided_at + n * INTERVAL '1 second'
                    FROM skills.lessons l, generate_series(1, 55) AS n
                    WHERE l.id = ?::uuid
                    """, fixture.ada().user().getId(), id);

            // Act and assert
            mockMvc.perform(in(fixture.tenant(), get("/skills/lessons/" + id), fixture.ada().jwt(), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.recurrences").value(55))
                    .andExpect(jsonPath("$.data.evidence.length()").value(50))
                    .andExpect(jsonPath("$.data.evidence[0].excerpt").value("Failed again 55"))
                    .andExpect(jsonPath("$.data.evidence[49].excerpt").value("Failed again 6"));
        }
    }

    @Nested
    class Paging {

        @Test
        void getLessons_pages_deliverEveryLessonOnceInOrderWithOneEtag() throws Exception {
            Fixture fixture = newFixture();
            // One creation time for every lesson, so only the id tie-breaker keeps the pages apart.
            insertBulk(fixture, 205, 0);
            insertLesson(fixture, fixture.ada(), "scoped", fixture.repositoryId(), "2026-09-01T00:00:00Z",
                    "2026-09-01T00:00:00Z");

            MvcResult first = okPage(fixture, pageOf(fixture, 1, null));
            String etag = pagedEtagOf(first);
            MvcResult second = okPage(fixture, pageOf(fixture, 2, etag));
            MvcResult third = okPage(fixture, pageOf(fixture, 3, etag));
            MvcResult beyond = okPage(fixture, pageOf(fixture, 4, etag));

            List<String> delivered = new ArrayList<>(idsOf(first));
            delivered.addAll(idsOf(second));
            delivered.addAll(idsOf(third));
            List<String> expected = jdbcTemplate.queryForList(
                    "SELECT id::text FROM skills.lessons WHERE organization_id = ? ORDER BY created_at DESC, id DESC",
                    String.class, fixture.tenant().organization().getId());
            assertEquals(206, expected.size());
            assertEquals(expected, delivered);
            assertEquals(206, new HashSet<>(delivered).size());
            assertEquals(List.of(100, 100, 6), List.of(idsOf(first).size(), idsOf(second).size(), idsOf(third).size()));
            assertEquals(etag, second.getResponse().getHeader(HttpHeaders.ETAG));
            assertEquals(etag, third.getResponse().getHeader(HttpHeaders.ETAG));
            assertEquals(etag, beyond.getResponse().getHeader(HttpHeaders.ETAG));
            // A request without page holds only the newest 100, so it is named by another form.
            assertNotEquals(etag, unpagedEtagOf(fixture, fixture.adaMachine().token()));

            assertEquals("206", read(first, "$.pagination.totalElements"));
            assertEquals("3", read(first, "$.pagination.totalPages"));
            assertEquals("1", read(first, "$.pagination.currentPage"));
            assertEquals("100", read(first, "$.pagination.pageSize"));
            assertEquals("false", read(first, "$.pagination.last"));
            assertEquals("3", read(third, "$.pagination.currentPage"));
            assertEquals("true", read(third, "$.pagination.last"));
            assertEquals("true", read(beyond, "$.pagination.empty"));
            assertEquals(0, idsOf(beyond).size());
            assertEquals(0, idsOf(okPage(fixture, pageOf(fixture, Integer.MAX_VALUE, etag))).size());
        }

        @Test
        void getLessons_amount_setsThePageSize() throws Exception {
            Fixture fixture = newFixture();
            insertBulk(fixture, 5, 1);

            MvcResult first = okPage(fixture, pageOf(fixture, 1, null).param(AMOUNT, "2"));
            MvcResult last = okPage(fixture, pageOf(fixture, 3, first.getResponse().getHeader(HttpHeaders.ETAG))
                    .param(AMOUNT, "2"));

            assertEquals(List.of("bulk 5", "bulk 4"),
                    JsonPath.read(first.getResponse().getContentAsString(), "$.data[*].title"));
            assertEquals(List.of("bulk 1"), JsonPath.read(last.getResponse().getContentAsString(), "$.data[*].title"));
            assertEquals("3", read(first, "$.pagination.totalPages"));
            assertEquals("true", read(last, "$.pagination.last"));
        }

        @Test
        void getLessons_lessonsChangedAfterPage1_laterPageAnswers409UntilPage1IsReadAgain() throws Exception {
            Fixture fixture = newFixture();
            String token = fixture.adaMachine().token();
            insertBulk(fixture, 150, 1);
            String etag = okPage(fixture, pageOf(fixture, 1, null)).getResponse().getHeader(HttpHeaders.ETAG);

            createLesson(fixture, fixture.adminJwt(), "Added between pages", null);

            machine(token, pageOf(fixture, 2, etag))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath(ERROR_CODE).value(LESSONS_CHANGED));
            String fresh = okPage(fixture, pageOf(fixture, 1, null)).getResponse().getHeader(HttpHeaders.ETAG);
            assertNotEquals(etag, fresh);
            machine(token, pageOf(fixture, 2, fresh))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(51));

            jdbcTemplate.update("UPDATE skills.lessons SET updated_at = TIMESTAMPTZ '2026-09-02' "
                    + "WHERE organization_id = ? AND title = 'bulk 1'", fixture.tenant().organization().getId());

            machine(token, pageOf(fixture, 2, fresh))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath(ERROR_CODE).value(LESSONS_CHANGED));
        }

        @Test
        void getLessons_lessonDeletedAfterPage1_laterPageAnswers409() throws Exception {
            Fixture fixture = newFixture();
            String token = fixture.adaMachine().token();
            insertBulk(fixture, 150, 1);
            String doomed = createLesson(fixture, fixture.adminJwt(), "Deleted between pages", fixture.repositoryId());
            String etag = okPage(fixture, pageOf(fixture, 1, null)).getResponse().getHeader(HttpHeaders.ETAG);

            mockMvc.perform(in(fixture.tenant(), delete("/skills/lessons/" + doomed), fixture.adminJwt(), null))
                    .andExpect(status().isOk());

            machine(token, pageOf(fixture, 2, etag))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath(ERROR_CODE).value(LESSONS_CHANGED));
            String fresh = okPage(fixture, pageOf(fixture, 1, null)).getResponse().getHeader(HttpHeaders.ETAG);
            assertNotEquals(etag, fresh);
            machine(token, pageOf(fixture, 2, fresh))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(50));
        }

        @Test
        void getLessons_etagQuotedOrBare_isAccepted() throws Exception {
            Fixture fixture = newFixture();
            insertBulk(fixture, 3, 1);
            String quoted = okPage(fixture, pageOf(fixture, 1, null)).getResponse().getHeader(HttpHeaders.ETAG);
            String bare = quoted.substring(1, quoted.length() - 1);

            machine(fixture.adaMachine().token(), pageOf(fixture, 2, quoted).param(AMOUNT, "2"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1));
            machine(fixture.adaMachine().token(), pageOf(fixture, 2, bare).param(AMOUNT, "2"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1));
        }

        @Test
        void getLessons_weakEtagOfPage1_isAcceptedUntilTheLessonsChange() throws Exception {
            Fixture fixture = newFixture();
            String token = fixture.adaMachine().token();
            insertBulk(fixture, 3, 1);
            // A proxy that compresses the answer hands the CLI the ETag header of page 1 as W/"v2-...".
            String weak = "W/" + pagedEtagOf(okPage(fixture, pageOf(fixture, 1, null)));

            machine(token, pageOf(fixture, 1, null).header(HttpHeaders.IF_NONE_MATCH, weak))
                    .andExpect(status().isNotModified());
            machine(token, pageOf(fixture, 2, weak).param(AMOUNT, "2"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1));
            machine(token, pageOf(fixture, 2, "W/" + unpagedEtagOf(fixture, token)).param(AMOUNT, "2"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.errorValues.etag").exists());

            createLesson(fixture, fixture.adminJwt(), "Added between pages", null);

            machine(token, pageOf(fixture, 2, weak).param(AMOUNT, "2"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath(ERROR_CODE).value(LESSONS_CHANGED));
        }

        @Test
        void getLessons_laterPageWithoutEtagOrPagingOutOfRange_returns422() throws Exception {
            Fixture fixture = newFixture();
            String token = fixture.adaMachine().token();

            machine(token, pageOf(fixture, 2, null))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath(ERROR_CODE).value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.etag").exists());
            machine(token, pageOf(fixture, 2, "\"stale\""))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.errorValues.etag").exists());
            machine(token, pageOf(fixture, 2, earlierFormEtagOf(fixture)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.errorValues.etag").exists());
            machine(token, pageOf(fixture, 2, unpagedEtagOf(fixture, token)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.errorValues.etag").exists());
            machine(token, pageOf(fixture, 0, null))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.errorValues.page").exists());
            machine(token, pageOf(fixture, 1, null).param(AMOUNT, "101"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.errorValues.amount").exists());
            machine(token, pageOf(fixture, 1, null).param(AMOUNT, "0"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.errorValues.amount").exists());
        }
    }

    @Nested
    class EtagForms {

        @Test
        void getLessons_page1WithTheEtagOfAnUnpagedRequest_returnsEveryLesson() throws Exception {
            Fixture fixture = newFixture();
            String token = fixture.adaMachine().token();
            insertBulk(fixture, 123, 1);
            // A CLI that sends no page stores this ETag next to the newest 100.
            String unpaged = unpagedEtagOf(fixture, token);

            MvcResult first = machine(token, pageOf(fixture, 1, null).param(AMOUNT, "100")
                    .header(HttpHeaders.IF_NONE_MATCH, unpaged))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(100))
                    .andExpect(jsonPath("$.pagination.totalElements").value(123))
                    .andReturn();
            String paged = pagedEtagOf(first);
            machine(token, pageOf(fixture, 2, paged).param(AMOUNT, "100"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(23));

            assertNotEquals(unpaged, paged);
        }

        @Test
        void getLessons_unpagedRequestWithItsOwnEtag_returns304() throws Exception {
            Fixture fixture = newFixture();
            String token = fixture.adaMachine().token();
            insertBulk(fixture, 123, 1);
            String unpaged = unpagedEtagOf(fixture, token);

            machine(token, get(DELIVERY).param(REMOTE_URL, fixture.remote()).header(HttpHeaders.IF_NONE_MATCH, unpaged))
                    .andExpect(status().isNotModified())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string(HttpHeaders.ETAG, unpaged))
                    .andExpect(content().string(""));
        }

        @Test
        void getLessons_page1WithItsOwnEtag_returns304() throws Exception {
            Fixture fixture = newFixture();
            String token = fixture.adaMachine().token();
            insertBulk(fixture, 123, 1);
            String paged = pagedEtagOf(okPage(fixture, pageOf(fixture, 1, null).param(AMOUNT, "100")));

            machine(token, pageOf(fixture, 1, null).param(AMOUNT, "100").header(HttpHeaders.IF_NONE_MATCH, paged))
                    .andExpect(status().isNotModified())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string(HttpHeaders.ETAG, paged))
                    .andExpect(content().string(""));
        }
    }

    @Nested
    class Search {

        private MockHttpServletRequestBuilder search(Fixture fixture, String search) {
            return get(DELIVERY).param(REMOTE_URL, fixture.remote()).param("search", search);
        }

        @Test
        void getLessons_search_matchesTitleOrBodyPartiallyAndCaseIgnoredAndReturnsBodies() throws Exception {
            Fixture fixture = newFixture();
            insertLesson(fixture, fixture.ada(), "Flyway first", fixture.repositoryId(), "2026-10-02T00:00:00Z", "2026-10-02T00:00:00Z");
            insertLesson(fixture, fixture.ada(), "Other", null, "2026-10-03T00:00:00Z", "2026-10-03T00:00:00Z");

            machine(fixture.adaMachine().token(), search(fixture, "LYWA"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].title").value("Flyway first"))
                    .andExpect(jsonPath("$.data[0].body").value("Body of Flyway first"))
                    .andExpect(jsonPath("$.data[0].repository").value("scratch"))
                    .andExpect(jsonPath("$.data[0].changed").value(false));
            machine(fixture.adaMachine().token(), search(fixture, "body of OTHER"))
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].title").value("Other"));
        }

        @Test
        void getLessons_withoutSearch_carriesNoBodies() throws Exception {
            Fixture fixture = newFixture();
            insertLesson(fixture, fixture.ada(), "Flyway first", fixture.repositoryId(), "2026-10-02T00:00:00Z", "2026-10-02T00:00:00Z");

            machine(fixture.adaMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].body").doesNotExist());
            machine(fixture.adaMachine().token(), search(fixture, " "))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].body").doesNotExist());
        }

        @Test
        void getLessons_searchWithWildcards_takesThemLiterally() throws Exception {
            Fixture fixture = newFixture();
            insertLesson(fixture, fixture.ada(), "Coverage at 100%", null, "2026-10-02T00:00:00Z", "2026-10-02T00:00:00Z");
            insertLesson(fixture, fixture.ada(), "Coverage at 1000", null, "2026-10-03T00:00:00Z", "2026-10-03T00:00:00Z");
            insertLesson(fixture, fixture.ada(), "snake_case names", null, "2026-10-04T00:00:00Z", "2026-10-04T00:00:00Z");
            insertLesson(fixture, fixture.ada(), "snakeXcase names", null, "2026-10-05T00:00:00Z", "2026-10-05T00:00:00Z");
            insertLesson(fixture, fixture.ada(), "path C:\\temp", null, "2026-10-06T00:00:00Z", "2026-10-06T00:00:00Z");

            machine(fixture.adaMachine().token(), search(fixture, "100%"))
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].title").value("Coverage at 100%"));
            machine(fixture.adaMachine().token(), search(fixture, "snake_case"))
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].title").value("snake_case names"));
            machine(fixture.adaMachine().token(), search(fixture, "C:\\temp"))
                    .andExpect(jsonPath("$.data.length()").value(1));
            machine(fixture.adaMachine().token(), search(fixture, "%"))
                    .andExpect(jsonPath("$.data.length()").value(1));
            machine(fixture.adaMachine().token(), search(fixture, "_"))
                    .andExpect(jsonPath("$.data.length()").value(1));
        }

        @Test
        void getLessons_search_neverFindsLessonsOfAnotherOrganization() throws Exception {
            Fixture fixture = newFixture();
            Fixture other = newFixture();
            insertLesson(other, other.ada(), "Flyway theirs", null, "2026-10-02T00:00:00Z", "2026-10-02T00:00:00Z");
            insertLesson(fixture, fixture.ada(), "Flyway ours", null, "2026-10-03T00:00:00Z", "2026-10-03T00:00:00Z");

            machine(fixture.adaMachine().token(), search(fixture, "flyway"))
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].title").value("Flyway ours"));
        }

        @Test
        void getLessons_search_combinesWithTheScopeSinceAndPaging() throws Exception {
            Fixture fixture = newFixture();
            insertLesson(fixture, fixture.ada(), "Flyway old", fixture.repositoryId(), "2026-10-01T00:00:00Z", "2026-10-01T00:00:00Z");
            insertLesson(fixture, fixture.ada(), "Flyway wide", null, "2026-10-02T00:00:00Z", "2026-10-02T00:00:00Z");
            insertLesson(fixture, fixture.ada(), "Flyway new", fixture.repositoryId(), "2026-10-03T00:00:00Z", "2026-10-03T00:00:00Z");
            insertLesson(fixture, fixture.ada(), "Unrelated", fixture.repositoryId(), "2026-10-04T00:00:00Z", "2026-10-04T00:00:00Z");

            // Newest first, two to a page; the second page needs no etag, and since marks the changed ones.
            machine(fixture.adaMachine().token(), search(fixture, "flyway").param("page", "1").param(AMOUNT, "2")
                    .param("since", "2026-10-02T12:00:00Z"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(2))
                    .andExpect(jsonPath("$.data[0].title").value("Flyway new"))
                    .andExpect(jsonPath("$.data[0].changed").value(true))
                    .andExpect(jsonPath("$.data[1].title").value("Flyway wide"))
                    .andExpect(jsonPath("$.data[1].changed").value(false))
                    .andExpect(jsonPath("$.pagination.totalElements").value(3));
            machine(fixture.adaMachine().token(), search(fixture, "flyway").param("page", "2").param(AMOUNT, "2"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].title").value("Flyway old"));
            // An unknown remote searches the organization-wide lessons only.
            machine(fixture.adaMachine().token(), get(DELIVERY).param(REMOTE_URL, "git@github.com:korurlabs/unknown.git")
                    .param("search", "flyway"))
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].title").value("Flyway wide"));
        }

        @Test
        void getLessons_search_carriesNoEtagAndIsNeverAnswered304() throws Exception {
            Fixture fixture = newFixture();
            insertLesson(fixture, fixture.ada(), "Flyway first", null, "2026-10-02T00:00:00Z", "2026-10-02T00:00:00Z");
            String etag = okPage(fixture, get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .getResponse().getHeader(HttpHeaders.ETAG);

            machine(fixture.adaMachine().token(), search(fixture, "flyway").header(HttpHeaders.IF_NONE_MATCH, etag))
                    .andExpect(status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().doesNotExist(HttpHeaders.ETAG))
                    .andExpect(jsonPath("$.data.length()").value(1));
        }

        @Test
        void getLessons_searchOver200Characters_returns422() throws Exception {
            Fixture fixture = newFixture();

            machine(fixture.adaMachine().token(), search(fixture, "x".repeat(201)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath(ERROR_CODE).value("GEN_VAL_001"));
            machine(fixture.adaMachine().token(), search(fixture, "x".repeat(200)))
                    .andExpect(status().isOk());
        }
    }

    @Nested
    class RateLimit {

        private static final int READS_PER_MINUTE = 600;

        private MockHttpServletRequestBuilder searchOf(Fixture fixture) {
            return get(DELIVERY).param(REMOTE_URL, fixture.remote()).param("search", "flyway");
        }

        @Test
        void getLessons_after600ReadsOfOneToken_answers429ToTheListAndTheSearchButNotToAnotherToken() throws Exception {
            Fixture fixture = newFixture();
            String token = fixture.adaMachine().token();
            insertLesson(fixture, fixture.ada(), "Flyway first", fixture.repositoryId(), "2026-10-02T00:00:00Z", "2026-10-02T00:00:00Z");
            String paged = pagedEtagOf(okPage(fixture, pageOf(fixture, 1, null)));
            // A search is charged like a page of the list, and so is a 304.
            machine(token, searchOf(fixture)).andExpect(status().isOk());
            for (int read = 3; read <= READS_PER_MINUTE; read++) {
                machine(token, pageOf(fixture, 1, null).header(HttpHeaders.IF_NONE_MATCH, paged))
                        .andExpect(status().isNotModified());
            }

            machine(token, pageOf(fixture, 1, null).header(HttpHeaders.IF_NONE_MATCH, paged))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath(ERROR_CODE).value("SKL_SEC_004"))
                    .andExpect(jsonPath("$.error.errorValues").doesNotExist())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().exists(HttpHeaders.RETRY_AFTER));
            machine(token, pageOf(fixture, 2, paged))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath(ERROR_CODE).value("SKL_SEC_004"));
            machine(token, searchOf(fixture))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath(ERROR_CODE).value("SKL_SEC_004"));
            machine(fixture.boMachine().token(), pageOf(fixture, 1, null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1));
        }

        @Test
        void addLesson_after60LessonsOfOneToken_answers429WithoutAddingButNotToAnotherToken() throws Exception {
            Fixture fixture = newFixture();
            String token = fixture.adaMachine().token();
            for (int lesson = 1; lesson <= LessonConstant.DELIVERY_PROPOSALS_PER_MINUTE; lesson++) {
                addFromCheckout(token, checkoutLesson(fixture.remote(), "Proposal " + lesson, false))
                        .andExpect(status().isCreated());
            }

            addFromCheckout(token, checkoutLesson(fixture.remote(), "One too many", false))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath(ERROR_CODE).value("SKL_SEC_004"))
                    .andExpect(jsonPath("$.error.errorValues").doesNotExist())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().exists(HttpHeaders.RETRY_AFTER));
            assertEquals(0L, count("SELECT count(*) FROM skills.lessons WHERE organization_id = ? AND title = 'One too many'",
                    fixture.tenant().organization().getId()));
            // The proposals of a token leave its reads and the proposals of another token alone.
            okPage(fixture, pageOf(fixture, 1, null));
            addFromCheckout(fixture.boMachine().token(), checkoutLesson(fixture.remote(), "From Bo", false))
                    .andExpect(status().isCreated());
        }
    }

    @Nested
    class ReadTimeLimit {

        private static final String READ_TIMED_OUT = "GEN_UPS_004";
        // The limit plus the time the database takes to cancel the statement and the request to end.
        private static final Duration ANSWERED_WITHIN = Duration.ofSeconds(LessonConstant.DELIVERY_READ_TIMEOUT_SECONDS + 3);

        /**
         * Takes an ACCESS EXCLUSIVE lock on the lessons, which even a read waits for, as a long
         * migration or a stuck transaction holds it. The session ends itself after 20 seconds idle,
         * so a read without a time limit makes the test fail instead of hang.
         */
        private Connection lockLessons() throws SQLException {
            Connection lock = jdbcTemplate.getDataSource().getConnection();
            lock.setAutoCommit(false);
            try (Statement statement = lock.createStatement()) {
                statement.execute("SET idle_in_transaction_session_timeout = '20s'");
                statement.execute("LOCK TABLE skills.lessons IN ACCESS EXCLUSIVE MODE");
            }
            return lock;
        }

        private Duration answerWhileLocked(String token, MockHttpServletRequestBuilder request) throws Exception {
            try (Connection lock = lockLessons()) {
                long started = System.nanoTime();
                try {
                    machine(token, request)
                            .andExpect(status().isServiceUnavailable())
                            .andExpect(jsonPath(ERROR_CODE).value(READ_TIMED_OUT));
                    return Duration.ofNanos(System.nanoTime() - started);
                } finally {
                    lock.rollback();
                }
            }
        }

        @Test
        void getLessons_lessonsLockedPastTheLimit_answers503InTimeAndReadsAgainOnceFree() throws Exception {
            Fixture fixture = newFixture();
            insertBulk(fixture, 3, 1);

            Duration waited = answerWhileLocked(fixture.adaMachine().token(), pageOf(fixture, 1, null));

            assertTrue(waited.compareTo(ANSWERED_WITHIN) < 0, "The read ended after " + waited);
            machine(fixture.adaMachine().token(), pageOf(fixture, 1, null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(3));
        }

        @Test
        void getLessons_searchedWhileLessonsLockedPastTheLimit_answers503InTime() throws Exception {
            Fixture fixture = newFixture();
            insertBulk(fixture, 3, 1);

            Duration waited = answerWhileLocked(fixture.adaMachine().token(),
                    get(DELIVERY).param(REMOTE_URL, fixture.remote()).param("search", "bulk"));

            assertTrue(waited.compareTo(ANSWERED_WITHIN) < 0, "The search ended after " + waited);
        }
    }

    @Nested
    class DetailAndDelete {

        @Test
        void getLesson_exists_returnsDetailWithCanEditOfTheTokensUser() throws Exception {
            Fixture fixture = newFixture();
            String id = createApprovedLesson(fixture, fixture.ada().jwt(), "Detail", null);

            machine(fixture.adaMachine().token(), get(DELIVERY + "/" + id))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.title").value("Detail"))
                    .andExpect(jsonPath("$.data.canEdit").value(true));
            machine(fixture.boMachine().token(), get(DELIVERY + "/" + id))
                    .andExpect(jsonPath("$.data.canEdit").value(false));
        }

        @Test
        void getLesson_ofAnotherOrganizationOrUnknown_returns404() throws Exception {
            Fixture fixture = newFixture();
            Fixture other = newFixture();
            String foreign = createLesson(other, other.adminJwt(), "Theirs", null);

            machine(fixture.adaMachine().token(), get(DELIVERY + "/" + foreign))
                    .andExpect(status().isNotFound()).andExpect(jsonPath(ERROR_CODE).value("SKL_NF_001"));
            machine(fixture.adaMachine().token(), get(DELIVERY + "/" + UUID.randomUUID()))
                    .andExpect(status().isNotFound());
            machine(fixture.adaMachine().token(), get(DELIVERY + "/not-a-uuid"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void deleteLesson_byAuthor_removesTheRow() throws Exception {
            Fixture fixture = newFixture();
            String id = createLesson(fixture, fixture.ada().jwt(), "Doomed", null);

            machine(fixture.adaMachine().token(), delete(DELIVERY + "/" + id)).andExpect(status().isOk());

            assertEquals(0L, rows(id));
        }

        @Test
        void deleteLesson_byAdminThroughTheMachineChain_removesAnotherMembersLesson() throws Exception {
            Fixture fixture = newFixture();
            Machine adminMachine = registerMachineForUser(fixture.tenant(),
                    fixture.tenant().admin().getUser().getId().toString(), "admin-laptop");
            String id = createLesson(fixture, fixture.ada().jwt(), "Doomed", null);

            machine(adminMachine.token(), delete(DELIVERY + "/" + id)).andExpect(status().isOk());

            assertEquals(0L, rows(id));
        }

        @Test
        void deleteLesson_byAnotherMember_returns403AndKeepsTheRow() throws Exception {
            Fixture fixture = newFixture();
            String id = createLesson(fixture, fixture.ada().jwt(), "Kept", null);

            machine(fixture.boMachine().token(), delete(DELIVERY + "/" + id))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath(ERROR_CODE).value("GEN_SEC_003"));
            assertEquals(1L, rows(id));
        }

        @Test
        void deleteLesson_ofAnotherOrganization_returns404() throws Exception {
            Fixture fixture = newFixture();
            Fixture other = newFixture();
            String foreign = createLesson(other, other.adminJwt(), "Theirs", null);

            machine(fixture.adaMachine().token(), delete(DELIVERY + "/" + foreign))
                    .andExpect(status().isNotFound());
            assertEquals(1L, rows(foreign));
        }
    }

    @Nested
    class TokenAccess {

        @Test
        void everyCall_withoutAMachineToken_returns401() throws Exception {
            Fixture fixture = newFixture();

            mockMvc.perform(get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath(ERROR_CODE).value("SKL_SEC_003"));
            mockMvc.perform(post(DELIVERY).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(delete(DELIVERY + "/" + UUID.randomUUID()))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void everyCall_userNoLongerMemberOfTheOrganization_isRefusedAndStoresNothing() throws Exception {
            Fixture fixture = newFixture();
            String id = createLesson(fixture, fixture.ada().jwt(), "Kept", null);
            jdbcTemplate.update("DELETE FROM shrine.organization_members WHERE user_id = ?", fixture.bo().user().getId());

            machine(fixture.boMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath(ERROR_CODE).value("ORG_SEC_001"));
            addFromCheckout(fixture.boMachine().token(), checkoutLesson(fixture.remote(), "Refused", false))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath(ERROR_CODE).value("ORG_SEC_001"));
            machine(fixture.boMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote()).param("search", "x"))
                    .andExpect(status().isForbidden());
            machine(fixture.boMachine().token(), get(DELIVERY + "/" + id)).andExpect(status().isForbidden());
            machine(fixture.boMachine().token(), delete(DELIVERY + "/" + id)).andExpect(status().isForbidden());
            assertEquals(0L, count("SELECT count(*) FROM skills.lessons WHERE title = 'Refused'"));
            assertEquals(1L, rows(id));
        }

        @Test
        void everyCall_userDisabled_answers403WithTheStatus() throws Exception {
            Fixture fixture = newFixture();
            jdbcTemplate.update("UPDATE shrine.users SET status = 'DISABLED'::shrine_identity_user_status_enum WHERE id = ?",
                    fixture.bo().user().getId());

            machine(fixture.boMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath(ERROR_CODE).value("GEN_SEC_002"))
                    .andExpect(jsonPath("$.error.errorValues.status").value("DISABLED"));
        }

        @Test
        void everyCall_membershipDisabled_answers403NotAMember() throws Exception {
            Fixture fixture = newFixture();
            jdbcTemplate.update("UPDATE shrine.organization_members SET status = 'DISABLED'::shrine_organization_member_status_enum "
                    + "WHERE user_id = ?", fixture.bo().user().getId());

            machine(fixture.boMachine().token(), get(DELIVERY).param(REMOTE_URL, fixture.remote()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath(ERROR_CODE).value("ORG_SEC_001"));
        }
    }
}
