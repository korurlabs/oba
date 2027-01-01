package com.korur.oba.apps.kaya.agentwork.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.controller.AgentRunControllerLogConstant;
import com.korur.oba.apps.kaya.agentwork.constant.controller.AgentRunControllerResponseConstant;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentPlanSubmitRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentPushAllowanceQueryRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunFailRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunFinishRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunJournalEntryRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunStartRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunTicketStartRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPushAllowanceResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunBriefResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.apps.kaya.dutyaction.dto.request.DutyActionProposalRequest;
import com.korur.oba.apps.kaya.dutyaction.service.DutyActionProposalService;
import com.korur.oba.apps.kaya.dutyjournal.dto.internal.DutyJournalTextsInternal;
import com.korur.oba.apps.kaya.dutyjournal.service.DutyJournalService;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * REST controller an agent's hosted session calls while it works on its own runs: the next run to start, the
 * start that serves the brief, the plan of a plan run, the journal entries, action proposals and ticket starts of a
 * duty run, the finish or failure that ends a run, and whether the session may push to a branch. It is the
 * agent's side of the agent loop; people use
 * {@link TicketAgentWorkController}, {@link TicketAgentRunController} and {@link AgentRunListController}.
 *
 * The agent loop, step by step:
 * - A person assigns an agent to a ticket in TODO, or presses Start in {@link TicketAgentWorkController}.
 *   Either queues a plan run: a {@link com.korur.oba.apps.kaya.agentwork.entity.AgentRun} of one of the kinds
 *   in {@link com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind}.
 * - Once that commits, {@link com.korur.oba.apps.kaya.agentwork.listener.AgentRunFireListener} fires the
 *   agent's routine, and the routine's vendor starts a hosted session with a fire text that names the run.
 * - The session calls {@link #startRun}, reads the brief, researches the ticket, proposes a plan with
 *   {@link #submitPlan} and ends the run with {@link #finishRun}.
 * - A person approves the plan or requests changes as plan feedback in
 *   {@link com.korur.oba.apps.kaya.plan.controller.PlanController}; {@link AgentRunService#queueAfterDecision}
 *   then queues a build run, or a new plan run, which is fired and started the same way.
 * - The build run's session pushes the ticket's branch, asking {@link #getPushAllowance} before each push,
 *   opens a pull request and reports it on its finish, which links the pull request to the ticket.
 * - A person can retry or cancel a run in {@link TicketAgentRunController}, and follows every run of the
 *   organization in {@link AgentRunListController}.
 *
 * A duty run works for a standing duty a person approved and has no ticket. Its session starts it here too, follows
 * the duty's goal and workflow from the brief, which also serves the latest entries of the duty's journal and
 * its latest refused and expired actions, writes what it saw, did and why with {@link #addJournalEntry}, proposes a
 * marketing action with {@link #proposeAction}, starts work on a ticket it made with {@link #startTicket}, and ends it
 * with {@link #finishRun} or {@link #failRun}.
 *
 * It is a separate class because its caller is not a person in the browser but the session, which has no
 * JWT. Every call carries the machine token an admin registered for the agent, and the base path sits under
 * /kaya/delivery, which only a machine token may call. The token names the organization and the machine's
 * user, so the request carries no X-Organization-ID, and the machine's user, the agent, is the caller. The
 * work goes to {@link AgentRunService}, {@link AgentRunQueryService}, {@link DutyJournalService} and
 * {@link DutyActionProposalService} with that agent; people's controllers pass an organization, board and ticket.
 *
 * A run is found only in the caller's own organization and only for the agent it belongs to: a person's
 * machine finds no run, and another agent's machine is refused with 403, so a session steered by text it
 * read cannot act on a run that is not its own.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kaya/delivery/agent-runs")
@Tag(name = "Agent Runs", description = "An agent session's own runs, authenticated by the agent's machine token: "
        + "next, start, plan, journal, action proposal, ticket start, finish, fail and push allowance")
public class AgentRunController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunController.class);

    private final AgentRunService agentRunService;
    private final AgentRunQueryService agentRunQueryService;
    private final DutyJournalService dutyJournalService;
    private final DutyActionProposalService dutyActionProposalService;
    private final LoggingService loggingService;

    /**
     * Returns the next run of the calling agent without starting it: the agent's oldest queued run on a
     * ticket that does not wait for another ticket whose build changes the same files. Only without one is it
     * the agent's oldest queued duty run, also when that one is older, and 204 when neither waits. A duty run is
     * returned without a ticket and a workflow; its brief names the workflow. The call changes nothing; the
     * session starts the returned run with {@link #startRun}.
     *
     * A session that a fire started does not need this call: its fire text
     * ({@link com.korur.oba.apps.kaya.agentwork.dto.AgentRunFireText}) names the run, and the session calls
     * {@link #startRun} with that id at once. This call serves a session started without a run id, as the
     * daily schedule does: it asks which run waits, starts that one, or ends on 204. A run a fire started
     * a session for starts only from that session, so the answer leaves out the session link, which holds
     * that session's id. The query is {@link AgentRunQueryService#findNext}.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-28
     */
    @GetMapping("/next")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get next agent run",
            description = "Returns the caller's oldest QUEUED run on a ticket that waits for no other ticket, without "
                    + "one its oldest QUEUED duty run, or 204 when neither waits or the caller is not an agent")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "204", description = "No run waits"),
            @ApiResponse(responseCode = "401", description = "KAY_SEC_003: token missing, unknown, revoked or "
                    + "expired, or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no longer "
                    + "acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has no "
                    + "Kaya access"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentRunResponse>> getNextRun(
            @Parameter(hidden = true) @GetUser User user) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.NEXT_RUN_REQUEST);

        Optional<AgentRunResponse> response = agentRunQueryService.findNext(user);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.NEXT_RUN_COMPLETED);

        return response.isPresent()
                ? ResponseUtil.ok(AgentRunControllerResponseConstant.RESPONSE_NEXT_RUN_RETRIEVED, response.get())
                : ResponseUtil.noContent();
    }

    /**
     * Tells the calling agent's session, before each push, whether it may push to a branch, and why.
     *
     * The calling agent is the agent user the request's machine token belongs to. A person's machine token may
     * call it too and is always allowed, because only agents are held to their own branches. The session's
     * push hook asks before every push and stops the push on a refusal.
     *
     * The allowance keeps an agent on its own work: it may push the branch a running build or fix run of it
     * was served in its brief, and once the pull request is open, that pull request's head while it has pushes
     * left. It may never push the default branch, a colleague's branch or another agent's pull request. Its own
     * pull request is refused once a push changed agent configuration, which a person must review, or while
     * Kaya cannot check and count its heads on GitHub yet. The hook sends its session id, so only the session
     * of the run that owns the branch may push it, not a plan run's session of the same agent. Each answer
     * carries its reason as a {@link com.korur.oba.apps.kaya.agentwork.enums.AgentPushAllowanceReason}.
     *
     * {@link AgentRunQueryService#findPushAllowance} decides; {@link AgentRunService#allowPush} also stamps an
     * allowance onto the agent's own open pull request, so a later push that skipped this check is noticed.
     */
    @GetMapping("/push-allowance")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get push allowance",
            description = "Tells the calling agent whether it may push to a branch, and why: allowed on the head of "
                    + "the agent's own open pull request while it has pushes left, and on the branch of a running run "
                    + "of the agent before its pull request is open, each only from the session of the run that owns "
                    + "the branch; refused once the agent's pull request changed "
                    + "agent configuration on any head, while a head of it could not be checked on GitHub yet, no "
                    + "approvals App is configured or the main GitHub App is not set up for the organization, on "
                    + "another agent's pull request and on any other branch. A "
                    + "caller that is not an agent is allowed. An allowance on the agent's own pull request is "
                    + "recorded on it, so a later push without one is noticed")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "KAY_SEC_003: token missing, unknown, revoked or "
                    + "expired, or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no longer "
                    + "acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has no "
                    + "Kaya access"),
            @ApiResponse(responseCode = "422", description = "GEN_VAL_001: repository missing, blank or longer "
                    + "than 200 characters, branch missing, blank or longer than 255 characters, or session id "
                    + "longer than 200 characters"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentPushAllowanceResponse>> getPushAllowance(
            @Parameter(hidden = true) @GetUser User user,
            @Valid @ModelAttribute @ParameterObject AgentPushAllowanceQueryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.PUSH_ALLOWANCE_REQUEST);

        AgentPushAllowanceResponse response = agentRunService.allowPush(user, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.PUSH_ALLOWANCE_COMPLETED);

        return ResponseUtil.ok(AgentRunControllerResponseConstant.RESPONSE_PUSH_ALLOWANCE_RETRIEVED, response);
    }

    /**
     * Starts a queued run for the calling agent's session and returns the run's brief. The session calls it
     * before any other work on the run, with the run id from its fire text or from {@link #getNextRun}.
     *
     * The brief, an {@link AgentRunBriefResponse}, is everything the session needs to do the run, served by
     * oba and never read from the repository checkout: the run's id, kind and deadline; the names of the agent
     * and of the person it works for, which every comment of the run starts with; the path of the workflow
     * file the run follows; the ticket with the title and description the run serves. A build or fix run also
     * gets the repository and branch to push to and the approved plan; a plan run gets every earlier plan
     * version of the ticket with the feedback people gave on it, so a new plan answers that feedback. A duty
     * run gets the goal, the workflow, the latest journal entries and the latest refused and expired actions
     * of its duty, and no ticket, repository, branch or plan.
     *
     * What a start changes, as {@link AgentRunService#start} does it:
     * - the run moves from {@link com.korur.oba.apps.kaya.agentwork.enums.AgentRunState#QUEUED} to
     *   {@link com.korur.oba.apps.kaya.agentwork.enums.AgentRunState#RUNNING} and records the session, a
     *   deadline after which the sweep times it out, and the ticket text it serves, so a later edit of the
     *   ticket cannot steer a build;
     * - the ticket moves from TODO to in progress in the agent's name; a duty run has no ticket to move;
     * - the agent's audit trail records the start.
     * A run whose ticket is gone, done or no longer assigned to the agent is cancelled instead, and so is a
     * duty run whose duty is stopped, paused, gone or given to another agent. A run whose repository's release
     * does not deliver its workflow fails instead.
     *
     * With the brief, the session follows the workflow file: a plan run proposes a plan with
     * {@link #submitPlan}, a build run pushes the branch and opens a pull request, a duty run works on the
     * goal of its duty and writes its journal with {@link #addJournalEntry}, and every run ends with
     * {@link #finishRun} or {@link #failRun}.
     */
    @PostMapping("/{runId}/start")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Start agent run",
            description = "Moves the caller's QUEUED run to RUNNING with the session's id and URL, moves the "
                    + "ticket to IN_PROGRESS in the agent's name and returns the brief. A duty run has no ticket: "
                    + "its brief holds the goal, workflow, latest journal entries and latest refused and expired "
                    + "actions of its duty. "
                    + "Of two starts that race, the second gets 409 and its session ends")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Malformed body"),
            @ApiResponse(responseCode = "401", description = "KAY_SEC_003: token missing, unknown, revoked or "
                    + "expired, or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no longer "
                    + "acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has no "
                    + "Kaya access, or the run belongs to another "
                    + "agent (KAY_AGW_001)"),
            @ApiResponse(responseCode = "404", description = "The caller's organization has no such run, or the "
                    + "caller is not an agent (KAY_AGW_012)"),
            @ApiResponse(responseCode = "409", description = "The run is not QUEUED (KAY_AGW_017), its ticket is "
                    + "closed and the run was cancelled (KAY_AGW_018), the agent runs as many runs as it may "
                    + "(KAY_AGW_020), the current release of the run's repository does not deliver its workflow "
                    + "and the run failed (KAY_AGW_026), the run waits for the build of another ticket that "
                    + "changes the same files (KAY_AGW_034), the session is not the one the run's fire "
                    + "started, or no fire named one, while Kaya requires it (KAY_AGW_044), or the duty of a "
                    + "duty run is stopped, paused, gone or belongs to another agent and the run was cancelled "
                    + "(KAY_AGW_052)"),
            @ApiResponse(responseCode = "422", description = "Missing session id, or a session URL that is not "
                    + "an HTTPS URL, or a release number below 1 (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentRunBriefResponse>> startRun(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID runId,
            @RequestBody @Valid AgentRunStartRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.START_RUN_REQUEST);

        agentRunService.start(user, runId, request.sessionId(), request.sessionUrl(), request.releaseNumber());
        AgentRunBriefResponse response = agentRunQueryService.getBrief(user, runId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.START_RUN_COMPLETED);

        return ResponseUtil.ok(AgentRunControllerResponseConstant.RESPONSE_RUN_STARTED, response);
    }

    /**
     * Stores the plan a RUNNING PLAN run proposes.
     */
    @PostMapping("/{runId}/plan")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Submit agent plan",
            description = "Stores the plan as the next version of the ticket's AGENT plan in Kaya, creating that "
                    + "plan with its first version, opens it for review again and comments in the agent's name that "
                    + "it waits for approval. A human ADMIN or OWNER approves it or requests changes as plan "
                    + "feedback; an earlier version that nobody decided on is superseded")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Malformed body"),
            @ApiResponse(responseCode = "401", description = "KAY_SEC_003: token missing, unknown, revoked or "
                    + "expired, or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no longer "
                    + "acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has no "
                    + "Kaya access, or the run belongs to another "
                    + "agent (KAY_AGW_001)"),
            @ApiResponse(responseCode = "404", description = "The caller's organization has no such run, or the "
                    + "caller is not an agent (KAY_AGW_012); the organization has no GitHub connection (KAY_AGW_040); "
                    + "the organization's GitHub App installation does not list the repository (KAY_AGW_041)"),
            @ApiResponse(responseCode = "409", description = "The run is not RUNNING (KAY_AGW_019), is not a PLAN "
                    + "run (KAY_AGW_022), or another version of the ticket was stored at the same time "
                    + "(KAY_AGW_024)"),
            @ApiResponse(responseCode = "422", description = "A field out of its limits (GEN_VAL_001), a "
                    + "repository agent runs may not work in (KAY_AGW_009), a repository other than the one of the "
                    + "duty that started the work on the ticket (KAY_AGW_055), a file scope entry that is not a "
                    + "repository path (KAY_AGW_006), an empty file scope on a ticket that is not worked "
                    + "without a pull request (a drill, or an incident with a playbook) (KAY_AGW_043), or a repository Kaya archived (KAY_VAL_002)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentPlanVersionResponse>> submitPlan(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID runId,
            @RequestBody @Valid AgentPlanSubmitRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.SUBMIT_PLAN_REQUEST);

        AgentPlanVersionResponse response = agentRunService.submitPlan(user, runId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.SUBMIT_PLAN_COMPLETED);

        return ResponseUtil.created(AgentRunControllerResponseConstant.RESPONSE_PLAN_SUBMITTED, response);
    }

    /**
     * Adds one entry to the journal of the duty the calling agent's RUNNING duty run works for: what the session
     * saw, what it did and why. The next runs of that duty read the entry in their brief.
     *
     * The duty is the one of the run, never one the caller names, so a session cannot write into the journal of
     * another duty. The request is not bean validated: a failed bean validation logs the rejected value, and these
     * texts may repeat what a customer wrote. {@link DutyJournalService#addEntry} checks the texts and the run.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param user    the calling agent
     * @param runId   the run that adds the entry
     * @param request the three texts of the entry
     * @return 201 with a message and no data
     */
    @PostMapping("/{runId}/journal")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Add agent run journal entry",
            description = "Adds what the session saw, what it did and why to the journal of the duty of the caller's "
                    + "RUNNING duty run. The texts are stored exactly as sent, and the brief of later runs of the duty "
                    + "serves them as data. A run adds at most 20 entries. The answer has no data")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Malformed body, or a run id that is not a UUID"),
            @ApiResponse(responseCode = "401", description = "KAY_SEC_003: token missing, unknown, revoked or "
                    + "expired, or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no longer "
                    + "acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has no "
                    + "Kaya access, or the run belongs to another agent (KAY_AGW_001)"),
            @ApiResponse(responseCode = "404", description = "The caller's organization has no such run, or the "
                    + "caller is not an agent (KAY_AGW_012)"),
            @ApiResponse(responseCode = "409", description = "The run works on a ticket (KAY_AGW_053), is not RUNNING, "
                    + "as after a stop of its duty (KAY_AGW_019), its duty is stopped, paused, gone or belongs to "
                    + "another agent (KAY_AGW_054), or the run already added 20 entries (KAY_DTY_008)"),
            @ApiResponse(responseCode = "422", description = "The observation (KAY_DTY_005), the action (KAY_DTY_006) "
                    + "or the reason (KAY_DTY_007) is missing, holds only spaces or separators, is longer than 2,000 "
                    + "characters, or holds a NUL character or an unpaired surrogate"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> addJournalEntry(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID runId,
            @RequestBody AgentRunJournalEntryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.ADD_JOURNAL_ENTRY_REQUEST);

        DutyJournalTextsInternal texts =
                new DutyJournalTextsInternal(request.observation(), request.action(), request.reason());
        dutyJournalService.addEntry(user, runId, texts);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.ADD_JOURNAL_ENTRY_COMPLETED);

        return ResponseUtil.created(AgentRunControllerResponseConstant.RESPONSE_JOURNAL_ENTRY_ADDED);
    }

    /**
     * Stores one marketing action that the calling agent's RUNNING duty run proposes for its duty, once it keeps the
     * fixed rules. The reviewer agent is meant to judge what is stored, but no proposal is run yet.
     *
     * The duty is the one of the run, never one the caller names. The request is not bean validated: a failed bean
     * validation logs the rejected value, and a proposal may repeat what a customer wrote.
     * {@link DutyActionProposalService#proposeAction} holds every rule.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2027-01-01
     * @param user    the calling agent
     * @param runId   the run that proposes the action
     * @param request the kind of action, its values, the reason and the expectation
     * @return 201 with a message and no data
     */
    @PostMapping("/{runId}/action-proposals")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Propose agent run action",
            description = "Stores a marketing action for the duty of the caller's RUNNING duty run; nothing is run. A "
                    + "later run may repeat an action that expired, or that was refused at least 7 days ago. A run "
                    + "proposes at most 20. The answer has no data")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Malformed body, or a run id that is not a UUID"),
            @ApiResponse(responseCode = "401", description = "KAY_SEC_003: token missing, unknown, revoked or "
                    + "expired, or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no longer "
                    + "acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has no "
                    + "Kaya access, or the run belongs to another agent (KAY_AGW_001)"),
            @ApiResponse(responseCode = "404", description = "The caller's organization has no such run, or the "
                    + "caller is not an agent (KAY_AGW_012)"),
            @ApiResponse(responseCode = "409", description = "The run works on a ticket (KAY_AGW_053), is not RUNNING, "
                    + "as after a stop of its duty (KAY_AGW_019), its duty is stopped, paused, gone or belongs to "
                    + "another agent (KAY_AGW_054), or the run already proposed 20 actions (KAY_DTY_018). Or the duty "
                    + "already has this action: it waits for a verdict (KAY_DTY_017, where proposableAgainFrom "
                    + "holds only if no verdict comes before it), is approved (KAY_DTY_027), was refused less than "
                    + "7 days ago (KAY_DTY_028, with proposableAgainFrom), or was last proposed by this same run "
                    + "(KAY_DTY_029)"),
            @ApiResponse(responseCode = "413", description = "KAY_VAL_012: body over 8 MiB"),
            @ApiResponse(responseCode = "422", description = "Unknown kind (KAY_DTY_013); values (KAY_DTY_014), a "
                    + "reason (KAY_DTY_015) or an expectation (KAY_DTY_016) that breaks its rules; values without "
                    + "exactly the names that the kind takes (KAY_DTY_019); or a value with a hidden character "
                    + "(KAY_DTY_020)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> proposeAction(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID runId,
            @RequestBody DutyActionProposalRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.PROPOSE_ACTION_REQUEST);

        dutyActionProposalService.proposeAction(user, runId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.PROPOSE_ACTION_COMPLETED);

        return ResponseUtil.created(AgentRunControllerResponseConstant.RESPONSE_ACTION_PROPOSED);
    }

    /**
     * Starts work on a ticket the calling agent made during its RUNNING duty run: the agent is put on the ticket and
     * a plan run is queued, whose plan waits for a decision like every other plan.
     *
     * The duty is the one of the run and the agent is the one of the token, never ones the caller names, so a session
     * cannot start work for another duty or agent. {@link AgentRunService#startTicketByDutyRun} holds every rule. The
     * answer has no data, because the session of the duty run does not work on the queued run: another session does.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param user    the calling agent
     * @param runId   the duty run that starts the ticket
     * @param request the ticket to start
     * @return 201 with a message and no data
     */
    @PostMapping("/{runId}/ticket-starts")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Start work on a ticket from a duty run",
            description = "Puts the caller on a ticket it made during its RUNNING duty run and queues a PLAN run for "
                    + "it. The plan may name only the repository of the duty. A person sets how many tickets the duty "
                    + "may start in 7 days; the default is 0, which starts none. The answer has no data")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Malformed body, or a run id or ticket id that is not a "
                    + "UUID"),
            @ApiResponse(responseCode = "401", description = "KAY_SEC_003: token missing, unknown, revoked or "
                    + "expired, or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no longer "
                    + "acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has no "
                    + "Kaya access, the run belongs to another agent (KAY_AGW_001), or the agent's role on the "
                    + "ticket's board is below MEMBER (KAZ_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "The caller's organization has no such run, or the "
                    + "caller is not an agent (KAY_AGW_012); the organization has no such ticket (KAY_AGW_039); the "
                    + "agent is not a member of the ticket's board (KAZ_NOT_002)"),
            @ApiResponse(responseCode = "409", description = "The run works on a ticket (KAY_AGW_053), is not RUNNING, "
                    + "as after a stop of its duty (KAY_AGW_019), or its duty is stopped, paused, gone or belongs to "
                    + "another agent (KAY_AGW_054); the duty already started as many tickets as it may in 7 days "
                    + "(KAY_DTY_009); the ticket is not a new one the agent made during this run, or it had an "
                    + "assignee before (KAY_DTY_010), is not in TODO (KAY_DTY_011), already had an agent run "
                    + "(KAY_DTY_012), or got another run at the same time (KAY_AGW_016)"),
            @ApiResponse(responseCode = "422", description = "The ticket id is missing (GEN_VAL_001), the agent cannot "
                    + "be started (KAY_AGW_011), or the agent has no Kazan access in the organization (APP_VAL_002)"),
            @ApiResponse(responseCode = "429", description = "The ticket used its PLAN runs of the day (GEN_API_004)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> startTicket(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID runId,
            @RequestBody @Valid AgentRunTicketStartRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.START_TICKET_REQUEST);

        agentRunService.startTicketByDutyRun(user, runId, request.ticketId());

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.START_TICKET_COMPLETED);

        return ResponseUtil.created(AgentRunControllerResponseConstant.RESPONSE_TICKET_STARTED);
    }

    /**
     * Ends a RUNNING run as SUCCEEDED.
     */
    @PostMapping("/{runId}/finish")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Finish agent run",
            description = "Ends the caller's RUNNING run as SUCCEEDED. A PLAN run must have submitted a plan; a "
                    + "BUILD run reports the pull request it opened in the approved plan's repository, and no "
                    + "other run reports one. A BUILD run on a ticket worked without a pull request (a drill, "
                    + "or an incident with a playbook) may report none: its steps change no code, and the finish moves the ticket to IN_REVIEW for a person to close. That pull request is read from GitHub and linked to the ticket "
                    + "when its repository is the GitHub organization's and its head branch is the run's, in that "
                    + "repository and not in a fork. The body may be left out for a run that reports no pull "
                    + "request. The answer leaves out the run's session link")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Malformed body"),
            @ApiResponse(responseCode = "401", description = "KAY_SEC_003: token missing, unknown, revoked or "
                    + "expired, or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no longer "
                    + "acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has no "
                    + "Kaya access, the run belongs to another "
                    + "agent (KAY_AGW_001), or the pull request comes from a fork or from a repository GitHub no "
                    + "longer has (KAY_AGW_002)"),
            @ApiResponse(responseCode = "404", description = "The caller's organization has no such run, or the "
                    + "caller is not an agent (KAY_AGW_012); the organization does not own the GitHub "
                    + "integration (KAY_AGW_040); the GitHub installation does not list the repository "
                    + "(KAY_AGW_041); GitHub has no such pull request (KAY_AGW_042); GitHub reports the pull "
                    + "request closed or merged (KAY_AGW_013)"),
            @ApiResponse(responseCode = "409", description = "The run is not RUNNING (KAY_AGW_019), a PLAN run "
                    + "submitted no plan (KAY_AGW_021), or the pull request or another open one of the ticket is "
                    + "linked already (KAY_AGW_025)"),
            @ApiResponse(responseCode = "422", description = "A pull request report that does not fit the kind "
                    + "(KAY_AGW_010), a URL that is not a GitHub pull request (KAY_AGW_003), a pull request in "
                    + "another repository than the approved plan's (KAY_AGW_004), or from another branch than the "
                    + "run's (KAY_AGW_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error"),
            @ApiResponse(responseCode = "502", description = "GitHub unreachable (GHB_UPS_001) or refused the App's "
                    + "credentials (GHB_UPS_002); nothing is stored and the run stays RUNNING"),
            @ApiResponse(responseCode = "503", description = "GitHub rate limit reached (GHB_UPS_003); nothing is "
                    + "stored and the run stays RUNNING")
    })
    public ResponseEntity<CustomResponse<AgentRunResponse>> finishRun(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID runId,
            @RequestBody(required = false) @Valid AgentRunFinishRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.FINISH_RUN_REQUEST);

        AgentRunResponse response = agentRunService.finish(user, runId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.FINISH_RUN_COMPLETED);

        return ResponseUtil.ok(AgentRunControllerResponseConstant.RESPONSE_RUN_FINISHED, response);
    }

    /**
     * Ends a RUNNING run as FAILED with the session's reason.
     */
    @PostMapping("/{runId}/fail")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Fail agent run",
            description = "Ends the caller's RUNNING run as FAILED, moves the ticket back to TODO and comments the "
                    + "kind, the reason and the session URL in the agent's name. The answer leaves out the run's "
                    + "session link")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Malformed body"),
            @ApiResponse(responseCode = "401", description = "KAY_SEC_003: token missing, unknown, revoked or "
                    + "expired, or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no longer "
                    + "acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has no "
                    + "Kaya access, or the run belongs to another "
                    + "agent (KAY_AGW_001)"),
            @ApiResponse(responseCode = "404", description = "The caller's organization has no such run, or the "
                    + "caller is not an agent (KAY_AGW_012)"),
            @ApiResponse(responseCode = "409", description = "The run is not RUNNING (KAY_AGW_019)"),
            @ApiResponse(responseCode = "422", description = "Missing reason, or a reason or detail out of its "
                    + "limits (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentRunResponse>> failRun(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID runId,
            @RequestBody @Valid AgentRunFailRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.FAIL_RUN_REQUEST);

        AgentRunResponse response = agentRunService.fail(user, runId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.FAIL_RUN_COMPLETED);

        return ResponseUtil.ok(AgentRunControllerResponseConstant.RESPONSE_RUN_FAILED, response);
    }
}
