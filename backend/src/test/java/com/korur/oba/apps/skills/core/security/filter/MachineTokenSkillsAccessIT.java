package com.korur.oba.apps.skills.core.security.filter;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.apps.skills.support.AbstractIngestIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The request access check closes every delivery handler to a machine token whose user has no Skills
 * grant, whatever the spelling of the path, and the token chain keeps ingest open: a plain path and a
 * percent-encoded path both answer 403 APP_SEC_001 on delivery and are accepted on ingest.
 */
class MachineTokenSkillsAccessIT extends AbstractIngestIT {

    private static final String APP_ACCESS_DENIED = "APP_SEC_001";
    private static final Pattern PATH_VARIABLE = Pattern.compile("\\{(\\w+)(?::[^}]*)?}");

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    private record Call(HttpMethod method, String template) {
    }

    private Machine machineWithoutSkills() throws Exception {
        Tenant tenant = newTenant();
        Machine machine = registerMachine(tenant, signIn(tenant, "ada"), "laptop");
        jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE "
                + "WHERE organization_id = ? AND app = 'SKILLS'::shrine_app_grant_app_enum", tenant.organization().getId());
        return machine;
    }

    private List<Call> deliveryCalls() {
        TreeSet<String> seen = new TreeSet<>();
        List<Call> calls = new ArrayList<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            for (String pattern : entry.getKey().getPatternValues()) {
                if (!pattern.startsWith("/skills/delivery")) {
                    continue;
                }
                Set<RequestMethod> methods = entry.getKey().getMethodsCondition().getMethods();
                HttpMethod method = methods.isEmpty() ? HttpMethod.GET : HttpMethod.valueOf(methods.iterator().next().name());
                if (seen.add(method + " " + pattern)) {
                    calls.add(new Call(method, pattern));
                }
            }
        }
        assertFalse(calls.isEmpty(), "No delivery handler found");
        return calls;
    }

    private static String filled(String template) {
        Matcher matcher = PATH_VARIABLE.matcher(template);
        StringBuilder path = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(path, UUID.randomUUID().toString());
        }
        matcher.appendTail(path);
        return path.toString();
    }

    /** Percent-encodes one letter: the second segment, and the third when it starts with a letter. */
    private static List<String> spellings(String path) {
        List<String> result = new ArrayList<>();
        result.add(path);
        result.add(path.replaceFirst("^/skills/delivery", "/skills/%64elivery"));
        String[] segments = path.split("/");
        if (segments.length > 3 && Character.isLetter(segments[3].charAt(0)) && !segments[3].matches("[0-9a-f-]{36}")) {
            segments[3] = "%" + Integer.toHexString(segments[3].charAt(0)) + segments[3].substring(1);
            result.add(String.join("/", segments));
        }
        return result;
    }

    private MvcResult call(Machine machine, HttpMethod method, String path) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.request(method, URI.create(path))
                        .header("Authorization", "Bearer " + machine.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andReturn();
    }

    @Test
    void deliveryPaths_tokenOfUserWithoutSkills_plainAndEncodedAnswer403AppAccessDenied() throws Exception {
        Machine machine = machineWithoutSkills();
        List<String> failures = new ArrayList<>();
        int checked = 0;

        for (Call call : deliveryCalls()) {
            for (String path : spellings(filled(call.template()))) {
                MvcResult result = call(machine, call.method(), path);
                checked++;
                String body = result.getResponse().getContentAsString();
                String code = body.isBlank() ? null : JsonPath.read(body, "$.error.code");
                if (result.getResponse().getStatus() != 403 || !APP_ACCESS_DENIED.equals(code)) {
                    failures.add(call.method() + " " + path + " answered " + result.getResponse().getStatus() + " " + code);
                }
            }
        }

        assertTrue(checked >= 6, "Too few delivery calls were checked: " + checked);
        assertTrue(failures.isEmpty(), "Delivery calls that were not refused:\n" + String.join("\n", failures));
    }

    @Test
    void deliveryPaths_encodedProposalsAndLessons_answer403AppAccessDenied() throws Exception {
        Machine machine = machineWithoutSkills();

        for (Call call : List.of(new Call(HttpMethod.POST, "/skills/%64elivery/proposals"),
                new Call(HttpMethod.GET, "/skills/delivery/%6cessons/" + UUID.randomUUID()),
                new Call(HttpMethod.POST, "/skills/delivery/proposals"))) {
            MvcResult result = call(machine, call.method(), call.template());
            assertEquals(403, result.getResponse().getStatus(), call.template());
            assertTrue(result.getResponse().getContentAsString().contains(APP_ACCESS_DENIED), call.template());
        }
    }

    @Test
    void ingest_tokenOfUserWithoutSkills_plainAndEncodedPathPassTheFilter() throws Exception {
        Machine machine = machineWithoutSkills();
        String body = json(batch(machine, sessionId(), remote(), List.of(event(1, "SessionStart"))));

        for (String path : List.of("/skills/ingest/batches", "/skills/%69ngest/batches", "/skills/ingest/%62atches")) {
            mockMvc.perform(MockMvcRequestBuilders.post(URI.create(path))
                            .header("Authorization", "Bearer " + machine.token())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk());
        }
    }
}
