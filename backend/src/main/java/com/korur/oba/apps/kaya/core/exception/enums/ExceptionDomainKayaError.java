package com.korur.oba.apps.kaya.core.exception.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes of Kaya (KAY), shared by every Kaya domain.
 *
 * The middle part of a code (SEC, VAL, NF, CFG, PLN, LSN, PIP, AGW, DTY) groups the codes for clients; the CFG
 * codes keep their numbers across the domains that version and deliver agent files, and their
 * constant names carry the domain that raises them. The
 * category decides the HTTP status and the exception that may carry the code, so a
 * KAY_VAL code that answers 409 has the STA category and is thrown as a ConflictException.
 * A code that answers two statuses has one constant per status. Users, organizations and
 * memberships belong to the platform, so their refusals carry platform codes, not KAY codes.
 */
public enum ExceptionDomainKayaError implements ExceptionDomainError {

    // ── Security (KAY_SEC) ───────────────────────────────────────────────────
    SEC_MEMBERSHIP_DISABLED("KAY_SEC_002", "The membership of this user or its organization is disabled.", ExceptionCategory.SEC),
    SEC_MACHINE_TOKEN_INVALID("KAY_SEC_003", "The machine token is missing, unknown, revoked or expired, or its machine is retired.", ExceptionCategory.AUT),
    SEC_RATE_LIMITED("KAY_SEC_004", "Too many requests; try again later.", ExceptionCategory.API),
    // KAY_SEC_007 is retired: it refused a batch whose git email no user of the organization held; the token alone identifies the person.

    // ── Validation (KAY_VAL) ─────────────────────────────────────────────────
    VAL_SESSION_OWNED_BY_OTHER_USER("KAY_VAL_001", "This session belongs to another user.", ExceptionCategory.STA),
    VAL_REPOSITORY_ARCHIVED("KAY_VAL_002", "The repository is archived.", ExceptionCategory.VAL),
    // KAY_VAL_005 is retired: it refused a batch whose machine name was not the token's machine; the token alone identifies the machine.
    VAL_MACHINE_NAME_DUPLICATE("KAY_VAL_006", "The user already has a machine with this machine name.", ExceptionCategory.STA),
    // KAY_VAL_007 is retired: it refused merging two people, which no longer exists.
    VAL_USAGE_OUT_OF_RANGE("KAY_VAL_009", "The usage values are out of range.", ExceptionCategory.API),
    // KAY_VAL_010 is retired: it refused changes to a merged person, which no longer exists.
    VAL_MACHINE_RETIRED("KAY_VAL_011", "The machine is retired; register the machine again to get a new token.", ExceptionCategory.STA),
    VAL_BODY_TOO_LARGE("KAY_VAL_012", "The request body exceeds the size limit.", ExceptionCategory.API),
    VAL_EVENT_INVALID("KAY_VAL_013", "An event of the batch is invalid.", ExceptionCategory.API),
    VAL_BATCH_EMPTY("KAY_VAL_014", "A batch needs events or usage.", ExceptionCategory.API),
    VAL_LINK_REFERENCE_INVALID("KAY_VAL_015", "An Operate ticket must be a key such as SEN-42, a pull request a https://github.com/ URL.", ExceptionCategory.VAL),
    VAL_ACCOUNT_LEARNED_CONCURRENTLY("KAY_VAL_016", "The account was recorded by a concurrent batch; send the batch again.", ExceptionCategory.STA),
    VAL_LESSONS_CHANGED("KAY_VAL_017", "The lessons changed while they were read page by page; read them again from page 1.", ExceptionCategory.STA),
    VAL_LESSON_EVIDENCE_URL_INVALID("KAY_VAL_018", "Evidence must link with https to github.com or to the ticket host of a repository of the organization, in at most 500 characters.", ExceptionCategory.VAL),
    VAL_REPOSITORY_EXISTS("KAY_VAL_019", "The organization already has a repository with this remote.", ExceptionCategory.STA),

    // ── Not Found (KAY_NF) ───────────────────────────────────────────────────
    NOT_RESOURCE_FOUND("KAY_NF_001", "The session, machine, user or repository was not found.", ExceptionCategory.NOT),
    NOT_VERSIONED_RESOURCE_FOUND("KAY_NF_001", "The pack, version, file or blob was not found.", ExceptionCategory.NOT),
    NOT_PLAN_FOUND("KAY_NF_001", "The plan, plan version or feedback was not found.", ExceptionCategory.NOT),
    NOT_LESSON_FOUND("KAY_NF_001", "The lesson or its repository was not found.", ExceptionCategory.NOT),

    // ── Versioned agent files (KAY_CFG): packs, versions, releases and their delivery ──
    // validation
    VALIDATION_RULES_BROKEN("KAY_CFG_001", "The files or the repository composition break one or more validation rules.", ExceptionCategory.VAL),
    // version
    VERSION_REBASE_REQUIRED("KAY_CFG_002", "The draft must be rebased on the current version, or the rebase has conflicts.", ExceptionCategory.STA),
    VERSION_NOT_A_DRAFT("KAY_CFG_014", "The version is not a draft; only a draft is edited, rebased, submitted or deleted.", ExceptionCategory.STA),
    VERSION_IN_REVIEW("KAY_CFG_015", "Another version of this pack is already in review.", ExceptionCategory.STA),
    VERSION_DRAFT_UNCHANGED("KAY_CFG_016", "The draft does not change its base version.", ExceptionCategory.STA),
    VERSION_NOT_RELEASED("KAY_CFG_018", "Only an approved or superseded version can be restored.", ExceptionCategory.STA),
    VERSION_DRAFT_REVIEWED("KAY_CFG_020", "The draft has been reviewed; it is kept with its reviews and cannot be deleted.", ExceptionCategory.STA),
    // release
    RELEASE_PATH_IN_TWO_OWNERS("KAY_CFG_003", "A path of the repository is given by two packs.", ExceptionCategory.STA),
    RELEASE_REMOTE_CHANGED("KAY_CFG_012", "The release was signed for an earlier remote URL of the repository; a new release is needed.", ExceptionCategory.STA),
    RELEASE_NOTHING_APPROVED("KAY_CFG_038", "No pack the repository would compose, nor an ancestor of one, has an approved version, so the repository would get no release.", ExceptionCategory.STA),
    // review
    REVIEW_NOT_ALLOWED("KAY_CFG_004", "This user may not review this version.", ExceptionCategory.SEC),
    REVIEW_VERSION_NOT_IN_REVIEW("KAY_CFG_017", "The version is not in review; only a version in review is reviewed.", ExceptionCategory.STA),
    // blob
    BLOB_HASH_MISMATCH("KAY_CFG_005", "The content does not match its SHA-256 hash.", ExceptionCategory.API),
    // KAY_CFG_007 and KAY_CFG_013 are retired: they refused revocation rules and lifts, which no longer exist.
    // pack tree and mounts
    PACK_NAME_TAKEN("KAY_CFG_008", "A pack with this name already exists in the organization.", ExceptionCategory.STA),
    PACK_IN_USE("KAY_CFG_035", "This pack is already used, so its name can no longer change.", ExceptionCategory.STA),
    PACK_DELETE_BLOCKED("KAY_CFG_036", "The pack is still used: it is required, it has child packs, or a repository composes it.", ExceptionCategory.STA),
    PACK_PARENT_CYCLE("KAY_CFG_037", "The new parent is the pack itself or a pack below it, so the pack would become its own ancestor.", ExceptionCategory.STA),
    PACK_MOUNT_INVALID("KAY_CFG_026", "The mount folder is not a valid repository path, or it lies inside or around another mount's folder.", ExceptionCategory.VAL),
    ITEM_LOCKED("KAY_CFG_031", "The item is locked by a required pack or is a guardrail; a child pack cannot override it.", ExceptionCategory.VAL),
    OVERRIDE_BASE_STALE("KAY_CFG_032", "The parent changed again; review its current version first.", ExceptionCategory.STA),
    MOUNT_RULE_UNSCOPED("KAY_CFG_034", "A rule of a pack mounted in a folder needs paths frontmatter whose every pattern lies under that folder.", ExceptionCategory.VAL),
    // seed
    SEED_BLOBS_MISSING("KAY_CFG_009", "Content the seed names has not been uploaded.", ExceptionCategory.VAL),
    SEED_NAME_TAKEN("KAY_CFG_010", "A pack with this name already exists in the organization.", ExceptionCategory.STA),
    SEED_TOO_LARGE("KAY_CFG_011", "The seed names more files or more content than one run takes.", ExceptionCategory.API),
    SEED_PARENT_FIXED("KAY_CFG_033", "The pack exists with another parent.", ExceptionCategory.STA),
    // delivery
    DELIVERY_PROPOSAL_SPANS_OWNERS("KAY_CFG_019", "A proposal changes the paths of one pack only; these paths come from several.", ExceptionCategory.VAL),
    DELIVERY_PROPOSAL_TARGET_PACK_REFUSED("KAY_CFG_040", "The receiving pack cannot take these files: the release does not deliver it, it does not inherit them from a parent pack, or they lie outside its folder.", ExceptionCategory.VAL),
    // render
    RENDER_INVALID_FILE("KAY_CFG_027", "The file cannot be read: its frontmatter, JSON or YAML is invalid, or a typed field is missing or of the wrong type.", ExceptionCategory.VAL),
    RENDER_NOT_DELIVERABLE("KAY_CFG_028", "No file kind accepts this path, so the Agents app does not deliver it.", ExceptionCategory.VAL),

    // ── Plans (KAY_PLN) ──────────────────────────────────────────────────────
    PLN_VERSION_NOT_LATEST("KAY_PLN_001", "Only the latest version of a plan is approved or sent back for changes.", ExceptionCategory.STA),
    PLN_FEEDBACK_INVALID("KAY_PLN_002", "The feedback needs a comment unless it approves, and both line bounds within the version or none.", ExceptionCategory.VAL),
    PLN_FEEDBACK_DELIVERED("KAY_PLN_003", "The feedback has been delivered to a session and can no longer be withdrawn.", ExceptionCategory.STA),
    PLN_DELIVERY_QUERY_INVALID("KAY_PLN_004", "Give either session ids, or a remote URL and a branch.", ExceptionCategory.API),
    PLN_AGENT_PLAN_DECIDED("KAY_PLN_005", "This agent plan is already approved or sent back, and its run is queued. A new version opens for review when the agent plans again.", ExceptionCategory.STA),
    PLN_AGENT_DECISION_FINAL("KAY_PLN_006", "A decision on an agent plan queued a run, so it cannot be withdrawn.", ExceptionCategory.STA),
    PLN_NOT_OPEN("KAY_PLN_007", "This plan was sent back for changes or closed, so it is no longer waiting for approval from its session.", ExceptionCategory.STA),

    // ── Lessons (KAY_LSN): the review of lessons ─────────────────────────────
    // KAY_LSN_003 stays unused: agent workflows already read it as "the proposal limit is reached".
    LSN_NOT_DECIDABLE("KAY_LSN_001", "This decision does not apply to the lesson in its current status.", ExceptionCategory.STA),
    LSN_OWN_DECISION("KAY_LSN_002", "A lesson is decided by someone other than its author or the owner of the agent that wrote it.", ExceptionCategory.SEC),

    // ── Duties (KAY_DTY) ─────────────────────────────────────────────────────
    NOT_DUTY_FOUND("KAY_DTY_001", "The duty was not found.", ExceptionCategory.NOT),
    STA_DUTY_VERSION_OUTDATED("KAY_DTY_002", "The duty was changed by someone else. Reload it and try again.", ExceptionCategory.STA),
    VAL_DUTY_AGENT_NOT_ACTIVE("KAY_DTY_003", "The agent of a duty must be an active agent of the organization.", ExceptionCategory.VAL),
    VAL_DUTY_NAMED_USER_NOT_ACTIVE_PERSON("KAY_DTY_004", "The named person of a duty must be an active person of the organization.", ExceptionCategory.VAL),
    VAL_DUTY_JOURNAL_OBSERVATION_INVALID("KAY_DTY_005", "The observation of a journal entry is required, can not be longer than 2000 characters and can not hold a NUL character or an unpaired surrogate.", ExceptionCategory.VAL),
    VAL_DUTY_JOURNAL_ACTION_INVALID("KAY_DTY_006", "The action of a journal entry is required, can not be longer than 2000 characters and can not hold a NUL character or an unpaired surrogate.", ExceptionCategory.VAL),
    VAL_DUTY_JOURNAL_REASON_INVALID("KAY_DTY_007", "The reason of a journal entry is required, can not be longer than 2000 characters and can not hold a NUL character or an unpaired surrogate.", ExceptionCategory.VAL),
    STA_DUTY_JOURNAL_RUN_FULL("KAY_DTY_008", "This agent run already added 20 entries to the journal of its duty, which is the most one run may add.", ExceptionCategory.STA),
    STA_DUTY_TICKET_START_LIMIT_REACHED("KAY_DTY_009", "The duty already started as many tickets as it may in 7 days.", ExceptionCategory.STA),
    STA_DUTY_TICKET_NOT_OF_RUN("KAY_DTY_010", "A duty run starts only a new ticket that its agent created during this run and that never had an assignee.", ExceptionCategory.STA),
    STA_DUTY_TICKET_NOT_TODO("KAY_DTY_011", "A duty run starts only a ticket in TODO.", ExceptionCategory.STA),
    STA_DUTY_TICKET_HAS_RUN("KAY_DTY_012", "This ticket already had an agent run, so a duty run can not start it.", ExceptionCategory.STA),
    VAL_DUTY_ACTION_KIND_UNKNOWN("KAY_DTY_013", "The kind of a proposed action is not on the list. The allowed kinds are ADS_CAMPAIGN_PAUSE, TAGS_TAG_PAUSE and SOCIAL_POST_PUBLISH.", ExceptionCategory.VAL),
    VAL_DUTY_ACTION_VALUES_INVALID("KAY_DTY_014", "A proposed action needs 1 to 20 values. A name starts with a letter from A to Z in either case, holds only such letters, digits, underscores, dots and hyphens, and can not be longer than 100 characters. Each value is required, can not be longer than 2000 characters, can not be only spaces or separators and can not hold a NUL character or an unpaired surrogate.", ExceptionCategory.VAL),
    VAL_DUTY_ACTION_REASON_INVALID("KAY_DTY_015", "The reason of a proposed action is required, can not be longer than 2000 characters, can not be only spaces or separators and can not hold a NUL character or an unpaired surrogate.", ExceptionCategory.VAL),
    VAL_DUTY_ACTION_EXPECTATION_INVALID("KAY_DTY_016", "The expectation of a proposed action is required, can not be longer than 2000 characters, can not be only spaces or separators and can not hold a NUL character or an unpaired surrogate.", ExceptionCategory.VAL),
    STA_DUTY_ACTION_ALREADY_PROPOSED("KAY_DTY_017", "This duty already has a proposed action with the same kind and values, which waits for a verdict. Another reason or expectation does not make it a new action. A later run of the duty may propose it again from the moment in proposableAgainFrom, but only if it got no verdict before then.", ExceptionCategory.STA),
    STA_DUTY_ACTION_RUN_FULL("KAY_DTY_018", "This agent run already proposed 20 actions, which is the most one run may propose.", ExceptionCategory.STA),
    VAL_DUTY_ACTION_VALUE_NAMES_WRONG("KAY_DTY_019", "The values do not have exactly the names that the kind of the proposed action takes. ADS_CAMPAIGN_PAUSE takes campaign, TAGS_TAG_PAUSE takes tag, and SOCIAL_POST_PUBLISH takes network and text.", ExceptionCategory.VAL),
    VAL_DUTY_ACTION_VALUE_NOT_VISIBLE("KAY_DTY_020", "A value of a proposed action holds a character that its reader can not see, such as a zero-width, direction-changing or control character. Tabs and line breaks are allowed. An emoji written with a variation selector or a zero-width joiner is refused too.", ExceptionCategory.VAL),
    VAL_DUTY_ACTION_VERDICT_REASON_INVALID("KAY_DTY_021", "The reason of a verdict is required, can not be longer than 2000 characters, can not be only spaces or separators and can not hold a NUL character or an unpaired surrogate.", ExceptionCategory.VAL),
    SEC_DUTY_ACTION_VERDICT_OWN_PROPOSAL("KAY_DTY_022", "An agent can not judge a proposed action of its own run or its own duty.", ExceptionCategory.SEC),
    STA_DUTY_ACTION_VERDICT_DUTY_NOT_ACTIVE("KAY_DTY_023", "The duty of this proposed action is stopped, paused or gone, so the action takes no verdict.", ExceptionCategory.STA),
    STA_DUTY_ACTION_ALREADY_JUDGED("KAY_DTY_024", "This proposed action already has a verdict, which can not be changed.", ExceptionCategory.STA),
    STA_DUTY_ACTION_EXPIRED("KAY_DTY_025", "This proposed action got no verdict within 12 hours, so it expired as refused.", ExceptionCategory.STA),
    NOT_DUTY_ACTION_PROPOSAL_FOUND("KAY_DTY_026", "The proposed action was not found.", ExceptionCategory.NOT),
    STA_DUTY_ACTION_ALREADY_APPROVED("KAY_DTY_027", "This duty already has an approved action with the same kind and values, so it can not be proposed again. Another reason or expectation does not make it a new action.", ExceptionCategory.STA),
    STA_DUTY_ACTION_RECENTLY_REFUSED("KAY_DTY_028", "The reviewer refused this action less than 7 days ago. A later run of the duty may propose it again from the moment in proposableAgainFrom.", ExceptionCategory.STA),
    STA_DUTY_ACTION_NEEDS_LATER_RUN("KAY_DTY_029", "This agent run made the latest proposal of this action, so only a later run of the duty may propose it again.", ExceptionCategory.STA),

    // ── Agent work (KAY_AGW): runs, plans and pull requests of agents on tickets ──
    // KAY_AGW_007, KAY_AGW_015 and KAY_AGW_030 are retired: they refused decisions on agent plans, which are now plan feedback.
    // KAY_AGW_008, KAY_AGW_014, KAY_AGW_027 to KAY_AGW_029, KAY_AGW_033 and KAY_AGW_035 to KAY_AGW_038 are retired: they refused review sends, releases of held runs and fix run retries; Kaya no longer queues fix runs.
    // KAY_AGW_050 is retired: it refused the start of a duty run while duty runs were switched off; duty runs start now.
    AGW_RUN_OF_ANOTHER_AGENT("KAY_AGW_001", "This agent run belongs to another agent.", ExceptionCategory.SEC),
    AGW_RUN_PULL_REQUEST_FROM_FORK("KAY_AGW_002", "The pull request comes from a fork, or from a repository GitHub no longer has. An agent run links only a pull request whose branch is in the repository itself.", ExceptionCategory.SEC),
    AGW_RUN_PULL_REQUEST_URL_INVALID("KAY_AGW_003", "The pull request URL must read https://github.com/{owner}/{repository}/pull/{number}.", ExceptionCategory.VAL),
    AGW_RUN_PULL_REQUEST_REPOSITORY_MISMATCH("KAY_AGW_004", "The pull request is in another repository than the approved plan names.", ExceptionCategory.VAL),
    AGW_RUN_PULL_REQUEST_BRANCH_MISMATCH("KAY_AGW_005", "The pull request comes from another branch than the run's brief names.", ExceptionCategory.VAL),
    AGW_PLAN_FILE_SCOPE_INVALID("KAY_AGW_006", "Each file scope entry is a path or directory prefix relative to the repository root: no leading slash, no backslash, no '.' or '..' segment and no control character.", ExceptionCategory.VAL),
    AGW_RUN_REPOSITORY_NOT_ALLOWED("KAY_AGW_009", "Agent runs may not work in this repository. Choose one of the repositories the organization allows for agent runs.", ExceptionCategory.VAL),
    AGW_RUN_PULL_REQUEST_REPORT("KAY_AGW_010", "A build run finishes with the URL of the pull request it opened, unless its ticket is worked without a pull request (a drill, or an incident with a playbook), and no other run reports a pull request.", ExceptionCategory.VAL),
    AGW_RUN_AGENT_NOT_STARTABLE("KAY_AGW_011", "The agent of this run is no longer assigned to the ticket, or it can no longer be started, so the run cannot be retried.", ExceptionCategory.VAL),
    AGW_RUN_NOT_FOUND("KAY_AGW_012", "Agent run not found.", ExceptionCategory.NOT),
    AGW_RUN_OPEN_PULL_REQUEST_NOT_FOUND("KAY_AGW_013", "No open pull request found: GitHub reports this pull request closed or merged. A build run finishes with the open pull request it opened.", ExceptionCategory.NOT),
    AGW_RUN_OPEN("KAY_AGW_016", "This ticket already has a queued or running agent run. Wait for it to end or cancel it first.", ExceptionCategory.STA),
    AGW_RUN_NOT_QUEUED("KAY_AGW_017", "This agent run is not queued, so it cannot start.", ExceptionCategory.STA),
    AGW_RUN_TICKET_CLOSED("KAY_AGW_018", "The ticket of this agent run is gone, done or no longer assigned to its agent, so the run was cancelled.", ExceptionCategory.STA),
    AGW_RUN_NOT_RUNNING("KAY_AGW_019", "This agent run is not running, so it cannot take this call.", ExceptionCategory.STA),
    AGW_RUN_AGENT_BUSY("KAY_AGW_020", "This agent already runs as many runs as it may. The run stays queued and starts when one of them ends.", ExceptionCategory.STA),
    AGW_RUN_PLAN_NOT_SUBMITTED("KAY_AGW_021", "A plan run finishes only after it submitted a plan.", ExceptionCategory.STA),
    AGW_RUN_NOT_PLAN_RUN("KAY_AGW_022", "Only a plan run submits a plan.", ExceptionCategory.STA),
    AGW_RUN_NOTHING_TO_RETRY("KAY_AGW_023", "This ticket has no failed, timed-out or cancelled agent run to retry, or the ticket is done.", ExceptionCategory.STA),
    AGW_PLAN_STORED_IN_PARALLEL("KAY_AGW_024", "Another plan version of this ticket was stored at the same time. Submit the plan again.", ExceptionCategory.STA),
    AGW_PULL_REQUEST_ALREADY_LINKED("KAY_AGW_025", "This pull request, or another open pull request of the ticket, is already linked to an agent run.", ExceptionCategory.STA),
    AGW_WORKFLOW_NOT_PUBLISHED("KAY_AGW_026", "The current release of this agent run's repository does not deliver the workflow of the run, so the run failed. An organization admin must add it to a pack the repository uses and approve it first.", ExceptionCategory.STA),
    AGW_RUN_TICKET_NOT_TODO("KAY_AGW_031", "A plan run starts only on a ticket in TODO.", ExceptionCategory.STA),
    AGW_RUN_PLAN_APPROVED("KAY_AGW_032", "The ticket has an approved plan, so it is built, not planned again. Retry the build instead.", ExceptionCategory.STA),
    AGW_RUN_WAITING("KAY_AGW_034", "This run waits for the build of another ticket that changes the same files, so it cannot start yet.", ExceptionCategory.STA),
    AGW_TICKET_NOT_FOUND("KAY_AGW_039", "Ticket not found.", ExceptionCategory.NOT),
    AGW_GITHUB_NOT_CONFIGURED("KAY_AGW_040", "GitHub is not connected for this organization.", ExceptionCategory.NOT),
    AGW_GITHUB_REPOSITORY_NOT_FOUND("KAY_AGW_041", "GitHub repository not found.", ExceptionCategory.NOT),
    AGW_GITHUB_PULL_REQUEST_NOT_FOUND("KAY_AGW_042", "Pull request not found on GitHub.", ExceptionCategory.NOT),
    AGW_PLAN_FILE_SCOPE_REQUIRED("KAY_AGW_043", "A plan names at least one file scope entry, unless its ticket is worked without a pull request: a drill, or an incident with a playbook.", ExceptionCategory.VAL),
    AGW_RUN_NOT_FIRED_SESSION("KAY_AGW_044", "Only the session the Agents app started for this agent run may start it.", ExceptionCategory.STA),
    AGW_REVIEW_NOT_REVIEWER_AGENT("KAY_AGW_045", "Only the reviewer agent may review plans, pull requests, config changes and proposed actions.", ExceptionCategory.SEC),
    AGW_REVIEW_REPOSITORY_NOT_ALLOWED("KAY_AGW_046", "The reviewer agent may not review pull requests in this repository.", ExceptionCategory.VAL),
    AGW_REVIEW_PULL_REQUEST_NOT_OPEN("KAY_AGW_047", "The pull request is closed or merged, so it can no longer be reviewed.", ExceptionCategory.STA),
    AGW_REVIEW_AUTHOR_NOT_MEMBER("KAY_AGW_048", "The reviewer agent reviews only pull requests opened by an active member of its organization.", ExceptionCategory.SEC),
    AGW_REVIEW_HEAD_MOVED("KAY_AGW_049", "The pull request got new commits since the review was written. Review the current head again.", ExceptionCategory.STA),
    AGW_REVIEW_OUTSIDE_FOLDER("KAY_AGW_051", "The reviewer agent may decide only what lies inside its folder of this repository. A person decides this one.", ExceptionCategory.VAL),
    AGW_RUN_DUTY_NOT_WANTED("KAY_AGW_052", "The duty of this agent run is stopped, paused, gone or belongs to another agent, so the run was cancelled.", ExceptionCategory.STA),
    AGW_RUN_NOT_DUTY_RUN("KAY_AGW_053", "This agent run works on a ticket, so it is not a duty run.", ExceptionCategory.STA),
    AGW_RUN_DUTY_NOT_ACTIVE_FOR_AGENT("KAY_AGW_054", "The duty of this agent run is stopped, paused, gone or belongs to another agent, so the run may no longer write for it.", ExceptionCategory.STA),
    AGW_PLAN_REPOSITORY_NOT_OF_DUTY("KAY_AGW_055", "The plan must name the repository of the duty that started the work on this ticket.", ExceptionCategory.VAL);

    // KAY_BRN_001 to KAY_BRN_003 are retired: they refused approvals and cancellations of branch runs, which no longer exist.

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainKayaError(String code, String message, ExceptionCategory category) {
        this.code = code;
        this.message = message;
        this.category = category;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }

    @Override
    public ExceptionCategory getCategory() {
        return category;
    }
}
