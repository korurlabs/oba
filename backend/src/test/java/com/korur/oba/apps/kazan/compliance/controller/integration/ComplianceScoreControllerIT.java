package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceScoreCalculation;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.service.impl.ComplianceScoreCalculateServiceImpl;
import com.korur.oba.dojo.exception.constant.ExceptionConstant;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * The compliance score and control endpoints against the Flyway-migrated database: an admin's writes keep
 * the stored score equal to the formula over the committed controls, also when two admins change
 * outcomes at the same moment (the row lock orders them), a name taken by a concurrent create
 * answers 409 and never 500, a control of another organization reads as not found, and a member only
 * reads.
 */
class ComplianceScoreControllerIT extends AbstractTenantIT {

    private static final String CONTROLS = "/kazan/compliance/controls";
    private static final String SCORE = "/kazan/compliance";

    @Autowired
    private ComplianceControlRepository controlRepository;

    private static String body(String name, int weight, String category) {
        return "{\"name\":\"%s\",\"expected\":\"expected\",\"weight\":%d,\"category\":%s}"
                .formatted(name, weight, category == null ? "null" : "\"" + category + "\"");
    }

    /**
     * Purpose:
     * Builds the body of a control edit without requirement links and with an empty asset list, based on the
     * given version.
     *
     * Bigger picture:
     * Every edit names the version it read and the full set of assets the control protects, or it is refused;
     * the score tests link no assets, since asset links never move the score.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param name the new name
     * @param weight the new weight
     * @param category the new category, or null
     * @param version the version the edit is based on
     * @return the request body
     */
    private static String updateBody(String name, int weight, String category, long version) {
        String body = body(name, weight, category);
        return body.substring(0, body.length() - 1) + ",\"requirementIds\":[],\"assetIds\":[],\"version\":" + version + "}";
    }

    /**
     * Purpose:
     * Reads the stored version of a control.
     *
     * Bigger picture:
     * A write must name the version stored now, so each test reads it right before the write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param controlId the control
     * @return its stored version
     */
    private long versionOf(String controlId) {
        return count("SELECT version FROM kazan.compliance_controls WHERE id = ?::uuid", controlId);
    }

    private String createControl(Tenant tenant, User caller, String name, int weight, String category) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(caller), body(name, weight, category)))
                .andExpect(status().isCreated()).andReturn();
        return read(result, "$.data.id");
    }

    private MockHttpServletRequestBuilder setOutcome(Tenant tenant, User caller, String controlId, String outcome) {
        return in(tenant, put(CONTROLS + "/" + controlId + "/outcome"), jwtOf(caller),
                "{\"outcome\":\"" + outcome + "\",\"version\":" + versionOf(controlId) + "}");
    }

    private ComplianceScoreCalculation formulaOverCommittedControls(Tenant tenant) {
        List<ComplianceControl> controls = controlRepository.findByOrganizationIdOrderByCategoryAscNumberAsc(
                tenant.organization().getId());
        return new ComplianceScoreCalculateServiceImpl().calculate(controls);
    }

    private long snapshotCount(Tenant tenant) {
        return count("SELECT count(*) FROM kazan.compliance_score_snapshots WHERE organization_id = ?",
                tenant.organization().getId());
    }

    @Test
    void getComplianceScore_organizationWithoutControls_isUnknownAndWritesNoRow() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, get(SCORE), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.scoreLevel").value("UNKNOWN"))
                .andExpect(jsonPath("$.data.scorePercentage").value(0))
                .andExpect(jsonPath("$.data.scorableControlCount").value(0));

        assertEquals(0, count("SELECT count(*) FROM kazan.compliance_scores WHERE organization_id = ?",
                tenant.organization().getId()));
    }

    @Test
    void adminFlow_createOutcomeWeightDelete_keepsScoreBreakdownAndTrendInStep() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        String first = createControl(tenant, admin, "first", 10, "DEVICES");
        String second = createControl(tenant, admin, "second", 30, "DEVICES");

        mockMvc.perform(in(tenant, get(SCORE), jwtOf(tenant.member().getUser()), null))
                .andExpect(jsonPath("$.data.scorePercentage").value(0))
                .andExpect(jsonPath("$.data.scoreLevel").value("CRITICAL"))
                .andExpect(jsonPath("$.data.scorableControlCount").value(2));

        mockMvc.perform(setOutcome(tenant, admin, first, "PASS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DONE"));
        mockMvc.perform(setOutcome(tenant, admin, second, "PARTIAL")).andExpect(status().isOk());

        // (10 + 15) of 40 is 62.5 and rounds up to 63.
        mockMvc.perform(in(tenant, get(SCORE), jwtOf(tenant.member().getUser()), null))
                .andExpect(jsonPath("$.data.scorePercentage").value(63))
                .andExpect(jsonPath("$.data.scoreLevel").value("LOW"))
                .andExpect(jsonPath("$.data.breakdownByCategory.DEVICES").value(63));

        mockMvc.perform(in(tenant, put(CONTROLS + "/" + first), jwtOf(admin), updateBody("first", 30, "DEVICES", versionOf(first))))
                .andExpect(status().isOk());
        // (30 + 15) of 60 is 75.
        mockMvc.perform(in(tenant, get(SCORE), jwtOf(admin), null))
                .andExpect(jsonPath("$.data.scorePercentage").value(75));

        mockMvc.perform(in(tenant, delete(CONTROLS + "/" + second), jwtOf(admin), null)).andExpect(status().isOk());
        mockMvc.perform(in(tenant, get(SCORE), jwtOf(admin), null))
                .andExpect(jsonPath("$.data.scorePercentage").value(100))
                .andExpect(jsonPath("$.data.scorableControlCount").value(1));

        mockMvc.perform(in(tenant, get(SCORE + "/trend?days=7"), jwtOf(admin), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].scorePercentage").value(100));
        assertEquals(formulaOverCommittedControls(tenant).scorePercentage(), 100);
    }

    @Test
    void textOnlyAndStatusOnlyEdits_writeNoSnapshot() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        String id = createControl(tenant, admin, "control", 10, "DEVICES");
        mockMvc.perform(setOutcome(tenant, admin, id, "PASS")).andExpect(status().isOk());
        long before = snapshotCount(tenant);

        mockMvc.perform(in(tenant, put(CONTROLS + "/" + id), jwtOf(admin), updateBody("renamed", 10, "DEVICES", versionOf(id))))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + id + "/status"), jwtOf(admin),
                        "{\"status\":\"IN_PROGRESS\",\"version\":" + versionOf(id) + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));
        mockMvc.perform(setOutcome(tenant, admin, id, "PASS")).andExpect(status().isOk());

        assertEquals(before, snapshotCount(tenant));
    }

    /**
     * Purpose:
     * Checks that an edit based on an older version answers 409 KAZ_STA_031 with the stored
     * version and changes nothing, and that an edit based on the stored version answers 200
     * with the version one higher.
     *
     * Bigger picture:
     * Two admins who opened the same control must not overwrite each other unseen; the client
     * sends back the version of its last read and shows a reload hint on 409.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception when a request cannot be performed or its body read
     */
    @Test
    void updateControl_staleVersionIs409WithTheStoredVersion_currentVersionIs200AndBumpsIt() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        MvcResult created = mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(admin), body("first", 10, "DEVICES")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.version").value(0))
                .andReturn();
        String id = read(created, "$.data.id");

        // 1. The other admin saves first, based on version 0
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + id), jwtOf(admin), updateBody("second", 10, "DEVICES", 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(1));

        // 2. A save still based on version 0 is refused with the stored version
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + id), jwtOf(admin), updateBody("stale", 40, "DEVICES", 0)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_031"))
                .andExpect(jsonPath("$.error.errorValues.version").value(1));
        assertEquals(1, count("SELECT count(*) FROM kazan.compliance_controls WHERE id = ?::uuid AND name = 'second' "
                + "AND weight = 10", id));

        // 3. A save based on the stored version passes and bumps it
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + id), jwtOf(admin), updateBody("third", 10, "DEVICES", 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("third"))
                .andExpect(jsonPath("$.data.version").value(2));
        assertEquals(2, versionOf(id));
    }

    /**
     * Purpose:
     * Checks that the outcome and status writes require a version and refuse a stale one.
     *
     * Bigger picture:
     * Every client write of a control is checked, not only the full edit.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception when a request cannot be performed or its body read
     */
    @Test
    void outcomeAndStatus_withoutVersionAre422_withStaleVersionAre409() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        String id = createControl(tenant, admin, "control", 10, "DEVICES");
        mockMvc.perform(setOutcome(tenant, admin, id, "PASS")).andExpect(status().isOk());

        mockMvc.perform(in(tenant, put(CONTROLS + "/" + id + "/outcome"), jwtOf(admin), "{\"outcome\":\"FAIL\"}"))
                .andExpect(status().isUnprocessableEntity());
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + id + "/outcome"), jwtOf(admin),
                        "{\"outcome\":\"FAIL\",\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_031"))
                .andExpect(jsonPath("$.error.errorValues.version").value(1));
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + id + "/status"), jwtOf(admin),
                        "{\"status\":\"IN_PROGRESS\",\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_031"));
        assertEquals(1, count("SELECT count(*) FROM kazan.compliance_controls WHERE id = ?::uuid AND outcome = 'PASS' "
                + "AND status = 'DONE'", id));
    }

    @Test
    void createControl_nameTaken_answers409WithTheNameCode() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        createControl(tenant, admin, "taken", 10, null);

        mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(admin), body("taken", 10, null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_020"));
    }

    @Test
    void createControl_sameNameInAnotherOrganization_isAllowed() throws Exception {
        Tenant tenantA = newTenant();
        Tenant tenantB = newTenant();

        createControl(tenantA, tenantA.admin().getUser(), "shared name", 10, null);
        createControl(tenantB, tenantB.admin().getUser(), "shared name", 10, null);
    }

    /**
     * Purpose:
     * Checks that a control create without a weight, or with a null one, is refused with 422 GEN_VAL_001
     * naming the weight field, and that no control is written.
     *
     * Bigger picture:
     * The weight is a required share of the score. It is a primitive int, so Jackson refuses a missing or
     * null value and {@link com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler} answers
     * with the field instead of a malformed JSON error, so the client can show which input is missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception when a request cannot be performed or its body read
     */
    @Test
    void createControl_missingOrNullWeight_answers422NamingTheWeight() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();

        // 1. The weight left out
        mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(admin), "{\"name\":\"missing\",\"expected\":\"expected\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.weight").value(ExceptionConstant.MSG_REQUIRED_VALUE));

        // 2. The weight sent as null
        mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(admin),
                        "{\"name\":\"null\",\"expected\":\"expected\",\"weight\":null}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.weight").value(ExceptionConstant.MSG_REQUIRED_VALUE));

        assertEquals(0, count("SELECT count(*) FROM kazan.compliance_controls WHERE organization_id = ?",
                tenant.organization().getId()));
    }

    /**
     * Purpose:
     * Checks that a control edit without a weight, or with a null one, is refused with 422 GEN_VAL_001
     * naming the weight field, and that the stored weight and version stay.
     *
     * Bigger picture:
     * An edit replaces every field the client owns, so a missing weight must never be read as 0 and
     * silently drop the control out of the score.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception when a request cannot be performed or its body read
     */
    @Test
    void updateControl_missingOrNullWeight_answers422NamingTheWeight() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        String id = createControl(tenant, admin, "control", 10, "DEVICES");

        // 1. The weight left out
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + id), jwtOf(admin),
                        "{\"name\":\"control\",\"expected\":\"expected\",\"requirementIds\":[],\"assetIds\":[],"
                                + "\"version\":0}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.weight").value(ExceptionConstant.MSG_REQUIRED_VALUE));

        // 2. The weight sent as null
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + id), jwtOf(admin),
                        "{\"name\":\"control\",\"expected\":\"expected\",\"weight\":null,\"requirementIds\":[],"
                                + "\"assetIds\":[],\"version\":0}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.weight").value(ExceptionConstant.MSG_REQUIRED_VALUE));

        assertEquals(1, count("SELECT count(*) FROM kazan.compliance_controls WHERE id = ?::uuid AND weight = 10 "
                + "AND version = 0", id));
    }

    @Test
    void createControl_invalidBody_answers422() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(tenant.admin().getUser()), body("n", 101, null)))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void controlOfAnotherOrganization_readsAsNotFoundOnEveryWrite() throws Exception {
        Tenant tenantA = newTenant();
        Tenant tenantB = newTenant();
        String idOfA = createControl(tenantA, tenantA.admin().getUser(), "private", 10, "DEVICES");
        User adminB = tenantB.admin().getUser();

        mockMvc.perform(in(tenantB, put(CONTROLS + "/" + idOfA), jwtOf(adminB), updateBody("x", 10, null, 0)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("KAZ_NOT_020"));
        mockMvc.perform(setOutcome(tenantB, adminB, idOfA, "PASS")).andExpect(status().isNotFound());
        mockMvc.perform(in(tenantB, put(CONTROLS + "/" + idOfA + "/status"), jwtOf(adminB),
                        "{\"status\":\"DONE\",\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(in(tenantB, delete(CONTROLS + "/" + idOfA), jwtOf(adminB), null))
                .andExpect(status().isNotFound());
        mockMvc.perform(in(tenantB, get(CONTROLS), jwtOf(adminB), null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));

        assertEquals(1, count("SELECT count(*) FROM kazan.compliance_controls WHERE id = ?::uuid", idOfA));
    }

    @Test
    void member_readsButCannotWrite() throws Exception {
        Tenant tenant = newTenant();
        String id = createControl(tenant, tenant.admin().getUser(), "control", 10, null);
        User member = tenant.member().getUser();

        mockMvc.perform(in(tenant, get(CONTROLS), jwtOf(member), null)).andExpect(status().isOk());
        mockMvc.perform(in(tenant, get(SCORE), jwtOf(member), null)).andExpect(status().isOk());
        mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(member), body("new", 10, null)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
        mockMvc.perform(setOutcome(tenant, member, id, "PASS")).andExpect(status().isForbidden());
        mockMvc.perform(in(tenant, delete(CONTROLS + "/" + id), jwtOf(member), null)).andExpect(status().isForbidden());
    }

    @Test
    void guest_canNeitherReadNorWrite() throws Exception {
        Tenant tenant = newTenant();
        User guest = createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.GUEST).getUser();

        mockMvc.perform(in(tenant, get(SCORE), jwtOf(guest), null))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
        mockMvc.perform(in(tenant, get(SCORE + "/trend"), jwtOf(guest), null))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
        mockMvc.perform(in(tenant, get(CONTROLS), jwtOf(guest), null))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
        mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(guest), body("new", 10, null)))
                .andExpect(status().isForbidden());
    }

    @Test
    void getComplianceScoreTrend_daysNotANumber_isRejected() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, get(SCORE + "/trend?days=week"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void listControls_unknownStatusFilter_isRejectedAsInvalid() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, get(CONTROLS + "?status=NOPE"), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void listControls_statusFilter_returnsOnlyMatchingControlsInDisplayOrder() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        createControl(tenant, admin, "no category", 1, null);
        String done = createControl(tenant, admin, "done control", 1, "COMPLIANCE");
        createControl(tenant, admin, "identity control", 1, "IDENTITY");
        mockMvc.perform(setOutcome(tenant, admin, done, "PASS")).andExpect(status().isOk());

        mockMvc.perform(in(tenant, get(CONTROLS), jwtOf(admin), null))
                .andExpect(jsonPath("$.data[0].name").value("identity control"))
                .andExpect(jsonPath("$.data[1].name").value("done control"))
                .andExpect(jsonPath("$.data[2].name").value("no category"));
        mockMvc.perform(in(tenant, get(CONTROLS + "?status=DONE"), jwtOf(admin), null))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("done control"));
    }

    @Test
    void concurrentOutcomeChanges_endWithARowEqualToTheFormula() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        String[] outcomes = {"PASS", "PARTIAL", "FAIL", "PASS", "NO_LICENSE", "PARTIAL"};
        List<String> ids = new ArrayList<>();
        for (int index = 0; index < outcomes.length; index++) {
            ids.add(createControl(tenant, admin, "control " + index, 7 + index * 11, index % 2 == 0 ? "DEVICES" : "COMPLIANCE"));
        }

        List<Callable<Integer>> writes = new ArrayList<>();
        for (int index = 0; index < outcomes.length; index++) {
            String id = ids.get(index);
            String outcome = outcomes[index];
            writes.add(() -> mockMvc.perform(setOutcome(tenant, admin, id, outcome)).andReturn().getResponse().getStatus());
        }

        for (int status : runTogether(writes)) {
            assertEquals(200, status);
        }

        ComplianceScoreCalculation expected = formulaOverCommittedControls(tenant);
        mockMvc.perform(in(tenant, get(SCORE), jwtOf(admin), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.scorePercentage").value(expected.scorePercentage()))
                .andExpect(jsonPath("$.data.scoreLevel").value(expected.scoreLevel().name()));
    }

    @Test
    void concurrentCreatesOfOneName_answerOneCreatedAndTheRest409() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();

        List<Callable<Integer>> writes = new ArrayList<>();
        for (int index = 0; index < 6; index++) {
            writes.add(() -> mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(admin), body("contested", 10, null)))
                    .andReturn().getResponse().getStatus());
        }

        List<Integer> statuses = runTogether(writes);

        assertEquals(1, statuses.stream().filter(status -> status == 201).count(), statuses.toString());
        assertEquals(5, statuses.stream().filter(status -> status == 409).count(), statuses.toString());
        assertEquals(1, count("SELECT count(*) FROM kazan.compliance_controls WHERE organization_id = ? AND name = 'contested'",
                tenant.organization().getId()));
        assertTrue(formulaOverCommittedControls(tenant).scorable());
    }

    /** Starts every call at the same moment and returns the results in call order. */
    private static <T> List<T> runTogether(List<Callable<T>> calls) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(calls.size());
        CountDownLatch ready = new CountDownLatch(calls.size());
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> call : calls) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    go.await();
                    return call.call();
                }));
            }
            assertTrue(ready.await(30, TimeUnit.SECONDS));
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }
}
