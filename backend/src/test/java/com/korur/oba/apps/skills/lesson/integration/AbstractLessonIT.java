package com.korur.oba.apps.skills.lesson.integration;

// 1. Framework-level
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.support.AbstractSessionIT;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base of the lesson tests: one organization with an author (Ada, a MEMBER with a machine), a second
 * MEMBER (Bo, with a machine), the tenant's ADMIN and OWNER, plus one repository recorded by Ada's
 * session. Only APPROVED lessons reach sessions, so a test of the delivery writes its lessons as an
 * ADMIN, has the OWNER approve them, or inserts them APPROVED.
 */
abstract class AbstractLessonIT extends AbstractSessionIT {

    /** The organization of one test and the people and the repository in it. */
    protected record Fixture(Tenant tenant, Person ada, Machine adaMachine, Person bo, Machine boMachine,
            String remote, String repositoryId) {

        RequestPostProcessor adminJwt() {
            return jwtOf(tenant.admin().getUser());
        }

        RequestPostProcessor ownerJwt() {
            return jwtOf(tenant.owner().getUser());
        }
    }

    protected Fixture newFixture() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Machine adaMachine = registerMachine(tenant, ada, "ada-laptop");
        Person bo = signIn(tenant, "bo");
        Machine boMachine = registerMachine(tenant, bo, "bo-laptop");
        String remote = remote();
        String session = ingestSession(adaMachine, remote, 1);
        String repositoryId = jdbcTemplate.queryForObject(
                "SELECT repository_id::text FROM skills.sessions WHERE organization_id = ? AND session_id = ?",
                String.class, tenant.organization().getId(), session);
        return new Fixture(tenant, ada, adaMachine, bo, boMachine, remote, repositoryId);
    }

    /** A second repository of the organization, recorded by Ada's machine; returns its id. */
    protected String secondRepository(Fixture fixture, String remote) throws Exception {
        String session = ingestSession(fixture.adaMachine(), remote, 1);
        return jdbcTemplate.queryForObject(
                "SELECT repository_id::text FROM skills.sessions WHERE organization_id = ? AND session_id = ?",
                String.class, fixture.tenant().organization().getId(), session);
    }

    protected static String lessonBody(String title, String body, String repositoryId) {
        StringBuilder json = new StringBuilder("{\"title\":\"").append(title).append("\",\"body\":\"").append(body)
                .append('"');
        if (repositoryId != null) {
            json.append(",\"repositoryId\":\"").append(repositoryId).append('"');
        }
        return json.append('}').toString();
    }

    /** POST /lessons as the given person; returns the id of the new lesson. */
    protected String createLesson(Fixture fixture, RequestPostProcessor jwt, String title, String repositoryId)
            throws Exception {
        MvcResult result = mockMvc.perform(in(fixture.tenant(), post("/skills/lessons"), jwt,
                        lessonBody(title, "Body of " + title, repositoryId)))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result, "$.data.id");
    }

    /**
     * POST /lessons as the given person, then approved by the tenant's OWNER, so that sessions get it
     * whoever wrote it; returns the id of the lesson.
     */
    protected String createApprovedLesson(Fixture fixture, RequestPostProcessor jwt, String title, String repositoryId)
            throws Exception {
        String id = createLesson(fixture, jwt, title, repositoryId);
        decide(fixture, fixture.ownerJwt(), id, "APPROVE", null).andExpect(status().isOk());
        return id;
    }

    /** POST /lessons/{lessonId}/decision as the given person; a null reason leaves it out. */
    protected ResultActions decide(Fixture fixture, RequestPostProcessor jwt, String lessonId, String decision,
            String reason) throws Exception {
        String body = "{\"decision\":\"" + decision + "\""
                + (reason == null ? "" : ",\"reason\":\"" + reason + "\"") + "}";
        return mockMvc.perform(in(fixture.tenant(), post("/skills/lessons/" + lessonId + "/decision"), jwt, body));
    }

    /** Inserts an APPROVED lesson row directly, with chosen timestamps, and returns its id. */
    protected String insertLesson(Fixture fixture, Person author, String title, String repositoryId,
            String createdAt, String updatedAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO skills.lessons (id, title, body, organization_id, repository_id, user_id, status, created_at,
                                          updated_at)
                VALUES (?, ?, ?, ?, ?::uuid, ?, 'APPROVED'::lesson_lesson_status_enum, ?::timestamptz, ?::timestamptz)
                """, id, title, "Body of " + title, fixture.tenant().organization().getId(), repositoryId,
                author.user().getId(), createdAt, updatedAt);
        return id.toString();
    }

    protected ResultActions machine(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header("Authorization", "Bearer " + token));
    }

    protected ResultActions addFromCheckout(String token, Map<String, Object> body) throws Exception {
        return machine(token, post("/skills/delivery/lessons").contentType(MediaType.APPLICATION_JSON).content(json(body)));
    }

    /** POST /delivery/lessons with the given token, which leaves the lesson PROPOSED; returns its id. */
    protected String proposeFromCheckout(String token, Fixture fixture, String title) throws Exception {
        return read(addFromCheckout(token, checkoutLesson(fixture.remote(), title, false))
                .andExpect(status().isCreated())
                .andReturn(), "$.data.id");
    }

    protected static Map<String, Object> checkoutLesson(String remote, String title, boolean repoWide) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("remoteUrl", remote);
        body.put("title", title);
        body.put("body", "Body of " + title);
        body.put("repoWide", repoWide);
        return body;
    }
}
