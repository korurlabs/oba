package com.korur.oba.dojo.security.interceptor;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

// 2. Third-party
import com.jayway.jsonpath.Configuration;
import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.Option;

// 3. Java SDK
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.token.enums.ApiTokenKind;
import com.korur.oba.dojo.security.token.service.ApiTokenService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.support.AbstractTenantIT;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Calls every handler that carries {@link RequiredUserAccess} as each role of an organization and
 * as callers without access, through the real interceptor, security chain and database. A refused
 * call must answer 403 with the code of the failed step; an allowed call must not be refused by the
 * interceptor. The handlers are read from the running application, so a handler added later joins
 * the matrix without a test change, and a changed annotation value fails here.
 *
 * A handler on a path the Kaya machine token reserves takes no JWT, so it is called with a machine
 * token of the same user in the same organization. A token acts only in its own organization, so the
 * unknown-organization and path-mismatch cases do not apply to it.
 */
class RequiredUserAccessMatrixIT extends AbstractTenantIT {

    private static final Pattern PATH_VARIABLE = Pattern.compile("\\{(\\w+)(?::[^}]*)?}");
    private static final Set<String> INTERCEPTOR_CODES = Set.of("ORG_SEC_001", "ORG_SEC_003", "ORG_SEC_005", "GEN_SEC_004", "APP_SEC_001");
    /**
     * Handlers outside the app packages whose service checks the app before it reads any record,
     * because everything they list belongs to records of that app. Listing documents without a
     * relation filter needs Otak access, since every document is owned by an Otak relation and
     * relations have no per-user visibility. Listing document folders needs the same Otak access,
     * since folders file the documents of relations and have no grants of their own. Moving or
     * deleting a document folder checks Otak access before it reads the folder, and uploading a file
     * document checks it before it reads the folder or the file. Keyed by
     * controller simple name and method name.
     */
    private static final Map<String, App> APP_CHECKED_BY_THE_SERVICE = Map.of(
            "DocumentController#listDocuments", App.OTAK,
            "DocumentController#uploadDocumentFile", App.OTAK,
            "DocumentFolderController#listDocumentFolders", App.OTAK,
            "DocumentFolderController#moveDocumentFolder", App.OTAK,
            "DocumentFolderController#deleteDocumentFolder", App.OTAK);
    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();
    private static final Configuration NULL_WHEN_MISSING =
            Configuration.defaultConfiguration().addOptions(Option.DEFAULT_PATH_LEAF_TO_NULL);

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @Autowired
    private ApiTokenService apiTokenService;

    /** Machine tokens issued in this test, keyed by user id and organization id. */
    private final Map<String, String> machineTokens = new HashMap<>();

    /** One annotated handler: its mapping, required role and a path template. */
    private record Target(HandlerMethod handler, RequestMappingInfo info, OrganizationMemberRole required) {

        String template() {
            return info.getPatternValues().iterator().next();
        }

        HttpMethod method() {
            Set<org.springframework.web.bind.annotation.RequestMethod> methods = info.getMethodsCondition().getMethods();
            return methods.isEmpty() ? HttpMethod.GET : HttpMethod.valueOf(methods.iterator().next().name());
        }

        boolean takesTheMachineToken() {
            return SecurityConstant.KAYA_MACHINE_TOKEN_PATHS.stream()
                    .anyMatch(pattern -> PATH_MATCHER.match(pattern, template()));
        }

        boolean namesTheOrganizationInThePath() {
            return template().contains("{organizationId}");
        }

        /**
         * The app that the handler's package belongs to, the app its service checks for a handler
         * outside the app packages listed in {@link RequiredUserAccessMatrixIT#APP_CHECKED_BY_THE_SERVICE},
         * or null for any other handler.
         */
        App app() {
            App checkedByTheService = APP_CHECKED_BY_THE_SERVICE.get(
                    handler.getBeanType().getSimpleName() + "#" + handler.getMethod().getName());
            if (checkedByTheService != null) {
                return checkedByTheService;
            }
            String prefix = "com.korur.oba.apps.";
            String packageName = handler.getBeanType().getPackageName();
            if (!packageName.startsWith(prefix)) {
                return null;
            }
            String segment = packageName.substring(prefix.length()).split("\\.")[0];
            return App.fromAppPackage(segment).orElse(null);
        }

        String label() {
            return handler.getBeanType().getSimpleName() + "#" + handler.getMethod().getName()
                    + " " + method() + " " + template() + " requires " + required;
        }
    }

    /** A signed-in user with one membership in the organization, or none. */
    private record Caller(String name, User user) {
    }

    private List<Target> annotatedHandlers() {
        List<Target> targets = new ArrayList<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            RequiredUserAccess access = entry.getValue().getMethodAnnotation(RequiredUserAccess.class);
            if (access != null && !entry.getKey().getPatternValues().isEmpty()) {
                targets.add(new Target(entry.getValue(), entry.getKey(), access.value()));
            }
        }
        assertFalse(targets.isEmpty(), "No annotated handler found, the matrix is empty");
        return targets;
    }

    private MockHttpServletRequestBuilder requestOf(Target target, String organizationId, User caller, String headerOrganization) {
        Matcher matcher = PATH_VARIABLE.matcher(target.template());
        StringBuilder uri = new StringBuilder();
        while (matcher.find()) {
            // {userId} names the caller, so a handler that lets anyone act on themselves, such as leaving
            // a chat channel, is not refused by its own service rule and only the interceptor decides.
            String value = switch (matcher.group(1)) {
                case SecurityConstant.PATH_VARIABLE_ORGANIZATION_ID -> organizationId;
                case "userId" -> caller.getId().toString();
                default -> UUID.randomUUID().toString();
            };
            matcher.appendReplacement(uri, value);
        }
        matcher.appendTail(uri);
        MockHttpServletRequestBuilder builder = MockMvcRequestBuilders.request(target.method(), uri.toString());
        if (target.takesTheMachineToken()) {
            builder.header("Authorization", "Bearer " + machineTokenOf(caller, organizationId));
        } else {
            builder.with(jwtOf(caller));
        }
        if (headerOrganization != null) {
            builder.header("X-Organization-ID", headerOrganization);
        }
        // A handler that consumes only one media type is not mapped for another, so the request
        // names the one it accepts; the body is irrelevant because the interceptor runs before it is read.
        MediaType contentType = target.info().getConsumesCondition().getConsumableMediaTypes().stream()
                .findFirst().orElse(MediaType.APPLICATION_JSON);
        return builder.contentType(contentType).content("{}");
    }

    /**
     * Registers an ACTIVE machine of the caller in the organization and issues its token, without the
     * access checks of the machine API, so callers that the matrix expects to be refused hold one too.
     */
    private String machineTokenOf(User caller, String organizationId) {
        return machineTokens.computeIfAbsent(caller.getId() + "/" + organizationId, key -> {
            UUID machineId = jdbcTemplate.queryForObject(
                    "INSERT INTO kaya.machines (organization_id, user_id, machine_name) VALUES (?::uuid, ?, ?) RETURNING id",
                    UUID.class, organizationId, caller.getId(), "matrix-" + uniqueSuffix());
            return apiTokenService.issue(ApiTokenKind.KAYA_MACHINE, machineId, caller, UUID.fromString(organizationId))
                    .plaintext();
        });
    }

    private Result call(Target target, Tenant tenant, User caller) throws Exception {
        return call(target, tenant.id(), caller);
    }

    private Result call(Target target, String organizationId, User caller) throws Exception {
        MvcResult result = mockMvc.perform(requestOf(target, organizationId, caller, organizationId)).andReturn();
        int status = result.getResponse().getStatus();
        String body = result.getResponse().getContentAsString();
        String code = status >= 400 && !body.isBlank()
                ? JsonPath.using(NULL_WHEN_MISSING).parse(body).read("$.error.code", String.class)
                : null;
        return new Result(status, code);
    }

    private record Result(int status, String code) {

        boolean refusedByTheInterceptor() {
            return status == 403 && code != null && INTERCEPTOR_CODES.contains(code);
        }

        boolean is(int expectedStatus, String expectedCode) {
            return status == expectedStatus && expectedCode.equals(code);
        }
    }

    private Tenant tenantWithGuest() {
        return newTenant();
    }

    private Caller guestOf(Tenant tenant) {
        User guest = createUser("kc-" + uniqueSuffix(), "guest" + uniqueSuffix() + "@" + tenant.domain());
        createMember(tenant.organization(), guest, OrganizationMemberRole.GUEST, OrganizationMemberStatus.ACTIVE);
        return new Caller("GUEST", guest);
    }

    private List<Caller> rolesOf(Tenant tenant) {
        return List.of(
                guestOf(tenant),
                new Caller("MEMBER", tenant.member().getUser()),
                new Caller("ADMIN", tenant.admin().getUser()),
                new Caller("OWNER", tenant.owner().getUser()));
    }

    private static OrganizationMemberRole roleOf(String name) {
        return OrganizationMemberRole.valueOf(name);
    }

    @Test
    void rolesBelowTheAnnotatedValue_areRefusedWithInsufficientPermissions() throws Exception {
        List<String> failures = new ArrayList<>();
        Tenant tenant = tenantWithGuest();
        List<Caller> callers = rolesOf(tenant);

        for (Target target : annotatedHandlers()) {
            for (Caller caller : callers) {
                if (roleOf(caller.name()).isAtLeast(target.required())) {
                    continue;
                }
                Result result = call(target, tenant, caller.user());
                if (!result.is(403, "ORG_SEC_003")) {
                    failures.add(caller.name() + " on " + target.label() + " answered " + result);
                }
            }
        }

        assertTrue(failures.isEmpty(), "Roles below the annotated value that were not refused:\n" + String.join("\n", failures));
    }

    @Test
    void rolesAtLeastTheAnnotatedValue_areNotRefusedByTheInterceptor() throws Exception {
        List<String> failures = new ArrayList<>();

        for (Target target : annotatedHandlers()) {
            // A handler that changes or deletes the organization gets a fresh one per call, so one
            // role's call cannot change what the next role sees.
            boolean destructive = target.namesTheOrganizationInThePath() || target.method() == HttpMethod.DELETE;
            Tenant shared = destructive ? null : tenantWithGuest();
            List<Caller> sharedCallers = destructive ? List.of() : rolesOf(shared);
            for (String roleName : List.of("GUEST", "MEMBER", "ADMIN", "OWNER")) {
                if (!roleOf(roleName).isAtLeast(target.required())) {
                    continue;
                }
                Tenant tenant = destructive ? tenantWithGuest() : shared;
                Caller caller = (destructive ? rolesOf(tenant) : sharedCallers).stream()
                        .filter(candidate -> candidate.name().equals(roleName)).findFirst().orElseThrow();
                Result result = call(target, tenant, caller.user());
                if (result.refusedByTheInterceptor()) {
                    failures.add(roleName + " on " + target.label() + " was refused: " + result);
                }
            }
        }

        assertTrue(failures.isEmpty(), "Allowed roles that the interceptor refused:\n" + String.join("\n", failures));
    }

    @Test
    void userWithoutMembership_isRefusedAsNotMemberOnEveryHandler() throws Exception {
        List<String> failures = new ArrayList<>();
        Tenant tenant = newTenant();
        Tenant foreign = newTenant();
        User outsider = foreign.owner().getUser();

        for (Target target : annotatedHandlers()) {
            Result result = call(target, tenant, outsider);
            if (!result.is(403, "ORG_SEC_001")) {
                failures.add("non-member on " + target.label() + " answered " + result);
            }
        }

        assertTrue(failures.isEmpty(), "Non-members that were not refused:\n" + String.join("\n", failures));
    }

    @Test
    void unknownOrganization_isRefusedLikeANonMemberOnEveryHandler() throws Exception {
        List<String> failures = new ArrayList<>();
        Tenant tenant = newTenant();
        String unknownOrganizationId = UUID.randomUUID().toString();

        for (Target target : annotatedHandlers()) {
            if (target.takesTheMachineToken()) {
                continue;
            }
            Result result = call(target, unknownOrganizationId, tenant.owner().getUser());
            if (!result.is(403, "ORG_SEC_001")) {
                failures.add("owner of another organization on " + target.label() + " answered " + result);
            }
        }

        assertTrue(failures.isEmpty(), "Unknown organizations that were not refused like a non-member:\n"
                + String.join("\n", failures));
    }

    @Test
    void disabledMember_isRefusedAsNotMemberOnEveryHandler() throws Exception {
        List<String> failures = new ArrayList<>();
        Tenant tenant = newTenant();
        jdbcTemplate.update("UPDATE shrine.organization_members SET status = 'DISABLED'::shrine_organization_member_status_enum "
                + "WHERE id = ?", tenant.owner().getId());

        for (Target target : annotatedHandlers()) {
            Result result = call(target, tenant, tenant.owner().getUser());
            if (!result.is(403, "ORG_SEC_001")) {
                failures.add("disabled owner on " + target.label() + " answered " + result);
            }
        }

        assertTrue(failures.isEmpty(), "Disabled members that were not refused:\n" + String.join("\n", failures));
    }

    @Test
    void memberOfDisabledOrganization_isRefusedWithOrganizationDisabledOnEveryHandler() throws Exception {
        List<String> failures = new ArrayList<>();
        Tenant tenant = newTenant();
        jdbcTemplate.update("UPDATE shrine.organizations SET status = 'DISABLED'::shrine_organization_status_enum WHERE id = ?",
                tenant.organization().getId());

        for (Target target : annotatedHandlers()) {
            Result result = call(target, tenant, tenant.owner().getUser());
            if (!result.is(403, "ORG_SEC_005")) {
                failures.add("owner of a disabled organization on " + target.label() + " answered " + result);
            }
        }

        assertTrue(failures.isEmpty(), "Members of a disabled organization that were not refused:\n"
                + String.join("\n", failures));
    }

    @Test
    void pathAndHeaderNamingDifferentOrganizations_areRefusedWithMismatchOnEveryPathHandler() throws Exception {
        List<String> failures = new ArrayList<>();
        Tenant tenant = newTenant();
        int checked = 0;

        for (Target target : annotatedHandlers()) {
            if (!target.namesTheOrganizationInThePath() || target.takesTheMachineToken()) {
                continue;
            }
            checked++;
            MvcResult mvcResult = mockMvc.perform(requestOf(target, tenant.id(), tenant.owner().getUser(),
                    UUID.randomUUID().toString())).andReturn();
            String body = mvcResult.getResponse().getContentAsString();
            String code = body.isBlank() ? null
                    : JsonPath.using(NULL_WHEN_MISSING).parse(body).read("$.error.code", String.class);
            if (mvcResult.getResponse().getStatus() != 400 || !"ORG_API_002".equals(code)) {
                failures.add(target.label() + " answered " + mvcResult.getResponse().getStatus() + " " + code);
            }
        }

        assertTrue(checked > 0, "No annotated handler names the organization in its path");
        assertTrue(failures.isEmpty(), "Path and header mismatches that were not refused:\n" + String.join("\n", failures));
    }

    private static boolean isDestructive(Target target) {
        return target.namesTheOrganizationInThePath() || target.method() == HttpMethod.DELETE;
    }

    private void grantToUser(Tenant tenant, User user, App app) {
        jdbcTemplate.update("INSERT INTO shrine.organization_app_grants (organization_id, app, user_id) "
                + "VALUES (?, ?::shrine_app_grant_app_enum, ?)", tenant.organization().getId(), app.name(), user.getId());
    }

    @Test
    void memberWithoutAnyGrant_isRefusedWithAppAccessDeniedOnEveryHandlerOfEachApp() throws Exception {
        List<String> failures = new ArrayList<>();
        Tenant shared = newTenantWithoutGrants();
        Map<App, Integer> checked = new java.util.EnumMap<>(App.class);

        for (Target target : annotatedHandlers()) {
            if (!OrganizationMemberRole.ADMIN.isAtLeast(target.required())) {
                continue;
            }
            // A handler that changes or deletes the organization or a member gets a fresh organization.
            Tenant tenant = isDestructive(target) ? newTenantWithoutGrants() : shared;
            Result result = call(target, tenant, tenant.admin().getUser());
            if (target.app() != null) {
                checked.merge(target.app(), 1, Integer::sum);
                if (!result.is(403, "APP_SEC_001")) {
                    failures.add("ADMIN without a grant on " + target.label() + " answered " + result);
                }
            } else if ("APP_SEC_001".equals(result.code())) {
                failures.add("ADMIN on " + target.label() + " outside the app packages was refused: " + result);
            }
        }

        for (App app : App.values()) {
            assertTrue(checked.getOrDefault(app, 0) > 0, "No annotated handler found for " + app);
        }
        assertTrue(failures.isEmpty(), "Members without a grant that were not refused per app:\n" + String.join("\n", failures));
    }

    @Test
    void roleBelowTheHandler_isRefusedWithInsufficientPermissionsBeforeTheAppCheck() throws Exception {
        List<String> failures = new ArrayList<>();
        Tenant tenant = newTenantWithoutGrants();
        Caller guest = guestOf(tenant);

        for (Target target : annotatedHandlers()) {
            if (target.app() == null || OrganizationMemberRole.GUEST.isAtLeast(target.required())) {
                continue;
            }
            Result result = call(target, tenant, guest.user());
            if (!result.is(403, "ORG_SEC_003")) {
                failures.add("GUEST without a grant on " + target.label() + " answered " + result);
            }
        }

        assertTrue(failures.isEmpty(), "Roles below the handler that met the app check first:\n" + String.join("\n", failures));
    }

    @Test
    void ownerWithoutAnyGrant_isNotRefusedWithAppAccessDeniedOnAnyHandler() throws Exception {
        List<String> failures = new ArrayList<>();
        Tenant tenant = newTenantWithoutGrants();

        for (Target target : annotatedHandlers()) {
            // A handler that changes or deletes the organization gets a fresh one per call.
            Tenant used = isDestructive(target) ? newTenantWithoutGrants() : tenant;
            Result result = call(target, used, used.owner().getUser());
            if (result.is(403, "APP_SEC_001")) {
                failures.add("OWNER without a grant on " + target.label() + " was refused: " + result);
            }
        }

        assertTrue(failures.isEmpty(), "Owners that were refused for the app:\n" + String.join("\n", failures));
    }

    @Test
    void directGrantOfOneApp_opensOnlyTheHandlersOfThatApp() throws Exception {
        for (App granted : App.values()) {
            List<String> failures = new ArrayList<>();
            Tenant shared = newTenantWithoutGrants();
            grantToUser(shared, shared.member().getUser(), granted);

            for (Target target : annotatedHandlers()) {
                if (target.app() == null || !OrganizationMemberRole.MEMBER.isAtLeast(target.required())) {
                    continue;
                }
                Tenant tenant = shared;
                if (isDestructive(target)) {
                    tenant = newTenantWithoutGrants();
                    grantToUser(tenant, tenant.member().getUser(), granted);
                }
                User member = tenant.member().getUser();
                Result result = call(target, tenant, member);
                boolean refused = result.is(403, "APP_SEC_001");
                if (target.app() == granted && refused) {
                    failures.add("MEMBER granted " + granted + " was refused on " + target.label());
                } else if (target.app() != granted && !refused) {
                    failures.add("MEMBER granted only " + granted + " answered " + result + " on " + target.label());
                }
            }

            assertTrue(failures.isEmpty(), "A direct grant of " + granted + " opened the wrong handlers:\n"
                    + String.join("\n", failures));
        }
    }

    @Test
    void everyRoleLevel_isPinnedByAtLeastOneHandler() {
        Set<OrganizationMemberRole> pinned = EnumSet.noneOf(OrganizationMemberRole.class);
        for (Target target : annotatedHandlers()) {
            pinned.add(target.required());
        }

        assertTrue(pinned.containsAll(EnumSet.of(OrganizationMemberRole.GUEST, OrganizationMemberRole.MEMBER,
                OrganizationMemberRole.ADMIN, OrganizationMemberRole.OWNER)),
                "The matrix does not exercise every role level; pinned: " + pinned);
    }

    /**
     * Purpose:
     * Pins the minimum role of every compliance handler: members and above read, admins write.
     *
     * Bigger picture:
     * Compliance records are shown to auditors as the organization's own statement, so only admins may change them,
     * and a new compliance handler with another role fails here until it is pinned on purpose.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void complianceControllers_joinTheMatrixWithMemberReadsAndAdminWrites() {
        Map<String, OrganizationMemberRole> pinned = new java.util.HashMap<>();
        for (Target target : annotatedHandlers()) {
            String controller = target.handler().getBeanType().getSimpleName();
            if (controller.equals("ComplianceScoreController") || controller.equals("ComplianceControlController")
                    || controller.equals("ComplianceFrameworkController")
                    || controller.equals("ComplianceRequirementController")
                    || controller.equals("ComplianceAssetController")
                    || controller.equals("ComplianceRiskController")
                    || controller.equals("ComplianceEvidenceController")
                    || controller.equals("ComplianceDiscoveryController")) {
                pinned.put(controller + "#" + target.handler().getMethod().getName(), target.required());
            }
        }

        assertTrue(pinned.equals(Map.ofEntries(
                Map.entry("ComplianceScoreController#getComplianceScore", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceScoreController#getComplianceScoreTrend", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceControlController#listControls", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceControlController#getControl", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceControlController#createControl", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceControlController#updateControl", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceControlController#setControlOutcome", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceControlController#setControlStatus", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceControlController#deleteControl", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceAssetController#listAssets", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceAssetController#getAsset", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceAssetController#listSupplierCandidates", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceAssetController#createAsset", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceAssetController#updateAsset", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceAssetController#deleteAsset", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceDiscoveryController#reviewAssets", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceDiscoveryController#listSources", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceDiscoveryController#syncNow", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceRiskController#listRisks", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceRiskController#getRisk", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceRiskController#createRisk", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceRiskController#updateRisk", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceRiskController#reviewRisk", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceRiskController#approveRisk", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceRiskController#deleteRisk", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceEvidenceController#listEvidence", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceEvidenceController#getEvidence", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceEvidenceController#createEvidence", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceEvidenceController#updateEvidence", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceEvidenceController#deleteEvidence", OrganizationMemberRole.ADMIN),
                Map.entry("ComplianceFrameworkController#listFrameworks", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceRequirementController#listRequirements", OrganizationMemberRole.MEMBER),
                Map.entry("ComplianceRequirementController#setRequirementApplicability", OrganizationMemberRole.ADMIN))),
                "The compliance handlers in the matrix differ from the expected roles: " + pinned);
    }

    /**
     * Purpose:
     * Pins the minimum role of every runbook handler: members and above read, admins write.
     *
     * Bigger picture:
     * A runbook is the guide an agent follows in a drill and that a vulnerability points to, so only admins may change
     * it, and a new runbook handler with another role fails here until it is pinned on purpose.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Test
    void runbookController_joinsTheMatrixWithMemberReadsAndAdminWrites() {
        Map<String, OrganizationMemberRole> pinned = new java.util.HashMap<>();
        for (Target target : annotatedHandlers()) {
            String controller = target.handler().getBeanType().getSimpleName();
            if (controller.equals("RunbookController")) {
                pinned.put(controller + "#" + target.handler().getMethod().getName(), target.required());
            }
        }

        assertTrue(pinned.equals(Map.ofEntries(
                Map.entry("RunbookController#listRunbooks", OrganizationMemberRole.MEMBER),
                Map.entry("RunbookController#getRunbook", OrganizationMemberRole.MEMBER),
                Map.entry("RunbookController#createRunbook", OrganizationMemberRole.ADMIN),
                Map.entry("RunbookController#updateRunbook", OrganizationMemberRole.ADMIN),
                Map.entry("RunbookController#deleteRunbook", OrganizationMemberRole.ADMIN))),
                "The runbook handlers in the matrix differ from the expected roles: " + pinned);
    }

    /**
     * Purpose:
     * Pins the minimum role of every playbook handler: members and above read, admins write.
     *
     * Bigger picture:
     * A playbook decides which runbooks an agent runs in an incident, so only admins may change it, and a new
     * playbook handler with another role fails here until it is pinned on purpose.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     */
    @Test
    void playbookController_joinsTheMatrixWithMemberReadsAndAdminWrites() {
        Map<String, OrganizationMemberRole> pinned = new java.util.HashMap<>();
        for (Target target : annotatedHandlers()) {
            String controller = target.handler().getBeanType().getSimpleName();
            if (controller.equals("PlaybookController")) {
                pinned.put(controller + "#" + target.handler().getMethod().getName(), target.required());
            }
        }

        assertTrue(pinned.equals(Map.ofEntries(
                Map.entry("PlaybookController#listPlaybooks", OrganizationMemberRole.MEMBER),
                Map.entry("PlaybookController#getPlaybook", OrganizationMemberRole.MEMBER),
                Map.entry("PlaybookController#createPlaybook", OrganizationMemberRole.ADMIN),
                Map.entry("PlaybookController#updatePlaybook", OrganizationMemberRole.ADMIN),
                Map.entry("PlaybookController#deletePlaybook", OrganizationMemberRole.ADMIN))),
                "The playbook handlers in the matrix differ from the expected roles: " + pinned);
    }

    /**
     * Purpose:
     * Pins the minimum role of the key sequence handlers: members and above read the prefixes, admins save them.
     *
     * Bigger picture:
     * Key prefixes shape every key an organization hands out, so a new key sequence handler with another role fails
     * here until it is pinned on purpose.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Test
    void keySequenceController_joinsTheMatrixWithMemberReadAndAdminWrite() {
        Map<String, OrganizationMemberRole> pinned = new java.util.HashMap<>();
        for (Target target : annotatedHandlers()) {
            String controller = target.handler().getBeanType().getSimpleName();
            if (controller.equals("KeySequenceController")) {
                pinned.put(controller + "#" + target.handler().getMethod().getName(), target.required());
            }
        }

        assertTrue(pinned.equals(Map.ofEntries(
                Map.entry("KeySequenceController#listPrefixes", OrganizationMemberRole.MEMBER),
                Map.entry("KeySequenceController#updatePrefixes", OrganizationMemberRole.ADMIN))),
                "The key sequence handlers in the matrix differ from the expected roles: " + pinned);
    }

    /**
     * Purpose:
     * Checks that the framework and requirement controllers map only the two lists and the
     * applicability write, and nothing else.
     *
     * Bigger picture:
     * Frameworks and requirements are global seed data written only by migrations. A new
     * create, update or delete endpoint on them would let one organization change what
     * every organization sees, so any extra mapping fails here first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void complianceFrameworksAndRequirements_stayReadOnly() {
        Set<String> mapped = new HashSet<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            String controller = entry.getValue().getBeanType().getSimpleName();
            if (controller.equals("ComplianceFrameworkController") || controller.equals("ComplianceRequirementController")) {
                for (RequestMethod method : entry.getKey().getMethodsCondition().getMethods()) {
                    mapped.add(controller + " " + method + " " + entry.getKey().getPatternValues().iterator().next());
                }
            }
        }

        assertEquals(Set.of(
                "ComplianceFrameworkController GET /kazan/compliance/frameworks",
                "ComplianceRequirementController GET /kazan/compliance/requirements",
                "ComplianceRequirementController PUT /kazan/compliance/requirements/{requirementId}/applicability"),
                mapped, "Frameworks and requirements map more than their reads and the applicability write");
    }

    @Test
    void kayaPackHandlers_joinTheMatrixWithMemberReadsAndOwnerChanges() {
        Set<String> controllers = Set.of("PackController", "PackParentController", "PackRequiredController");
        Map<String, OrganizationMemberRole> pinned = new java.util.HashMap<>();
        for (Target target : annotatedHandlers()) {
            String controller = target.handler().getBeanType().getSimpleName();
            if (controllers.contains(controller)) {
                pinned.put(controller + "#" + target.handler().getMethod().getName(), target.required());
            }
        }

        assertTrue(pinned.equals(Map.ofEntries(
                Map.entry("PackController#getPacks", OrganizationMemberRole.MEMBER),
                Map.entry("PackController#getPack", OrganizationMemberRole.MEMBER),
                Map.entry("PackController#createPack", OrganizationMemberRole.OWNER),
                Map.entry("PackController#updatePack", OrganizationMemberRole.OWNER),
                Map.entry("PackController#deletePack", OrganizationMemberRole.OWNER),
                Map.entry("PackParentController#setParent", OrganizationMemberRole.OWNER),
                Map.entry("PackRequiredController#setRequired", OrganizationMemberRole.OWNER))),
                "The Kaya pack handlers in the matrix differ from the expected roles: " + pinned);
    }
}
