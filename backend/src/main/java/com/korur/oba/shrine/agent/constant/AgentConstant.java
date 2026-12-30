package com.korur.oba.shrine.agent.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;

// 4. Internal

/**
 * Field names, audit keys and fixed values of agents.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentConstant {

    private AgentConstant() {
    }

    // An agent user is stored under an address no person can own: the .invalid top-level domain is
    // reserved and never resolves, so no invitation or mail can reach it.
    public static final String AGENT_EMAIL_PREFIX = "agent-";
    public static final String AGENT_EMAIL_DOMAIN = "@agents.oba.invalid";

    // The unique index that keeps one live agent name per organization, ignoring case.
    public static final String AGENT_NAME_UNIQUE_INDEX = "users_agent_organization_id_first_name_uk";

    // Error value and audit field names.
    public static final String FIELD_AGENT_ID = "agentId";
    public static final String FIELD_NAME = "name";
    public static final String FIELD_FLOW = "flow";
    public static final String FIELD_PROVIDER = "provider";
    public static final String FIELD_ROLE = "role";
    public static final String FIELD_APPS = "apps";
    public static final String FIELD_STATUS = "status";
    public static final String FIELD_TOKEN_ID = "tokenId";
    public static final String FIELD_TOKEN_PREFIX = "tokenPrefix";
    public static final String FIELD_EXPIRES_AT = "expiresAt";
    public static final String FIELD_REVOKED_TOKEN_ID = "revokedTokenId";
    public static final String FIELD_RETIRED_MACHINES = "retiredMachines";
    public static final String FIELD_SOFT_DELETED = "softDeleted";
    public static final String FIELD_ACTION = "action";
    public static final String FIELD_USER_ID = "userId";
    public static final String FIELD_OWNER_USER_ID = "ownerUserId";

    // Actions an agent may not take as the caller (AGT_SEC_002). An agent never closes, deletes or
    // outlives its work and never mints a credential, so a prompt-injected run cannot widen its reach.
    public static final String ACTION_TICKET_DONE = "TICKET_DONE";
    public static final String ACTION_TICKET_DELETE = "TICKET_DELETE";
    // Nor does an agent rewrite a ticket's title or description: a person approves a plan against
    // that text, and the build run must work from what was approved.
    public static final String ACTION_TICKET_TEXT_EDIT = "TICKET_TEXT_EDIT";
    public static final String ACTION_ORGANIZATION_LEAVE = "ORGANIZATION_LEAVE";
    public static final String ACTION_SKILLS_MACHINE_CREATE = "SKILLS_MACHINE_CREATE";
    public static final String ACTION_SKILLS_TOKEN_ROTATE = "SKILLS_TOKEN_ROTATE";
    // Nor does an agent change what Skills delivers into people's sessions, erase the record of its own
    // runs or cut off the machine token its runs record with.
    public static final String ACTION_SKILLS_ACCESS = "SKILLS_ACCESS";
    public static final String ACTION_SKILLS_LESSON_CREATE = "SKILLS_LESSON_CREATE";
    public static final String ACTION_SKILLS_LESSON_UPDATE = "SKILLS_LESSON_UPDATE";
    public static final String ACTION_SKILLS_LESSON_DELETE = "SKILLS_LESSON_DELETE";
    public static final String ACTION_SKILLS_PLAN_FEEDBACK = "SKILLS_PLAN_FEEDBACK";
    public static final String ACTION_SKILLS_SESSION_DELETE = "SKILLS_SESSION_DELETE";
    public static final String ACTION_SKILLS_TOKEN_REVOKE = "SKILLS_TOKEN_REVOKE";
    public static final String ACTION_SKILLS_MACHINE_RETIRE = "SKILLS_MACHINE_RETIRE";
    // Nor does an agent read the pull requests of the organization's repositories through Kazan's GitHub
    // reads, or list, preview, create, edit or delete pull request shares through the API: a steered run must
    // not read the pull requests of every repository. The server itself shares the pull request an agent's
    // BUILD run links, with the checks a person's share passes.
    public static final String ACTION_KAZAN_GITHUB_ACCESS = "KAZAN_GITHUB_ACCESS";
    public static final String ACTION_KAZAN_PULL_REQUEST_SHARE_ACCESS = "KAZAN_PULL_REQUEST_SHARE_ACCESS";
    // Nor does an agent use Kazan chat or daily updates through the API: a steered run must not post private
    // text where every member reads it. The server itself posts the agent's notices, replies and daily card.
    public static final String ACTION_KAZAN_CHAT_ACCESS = "KAZAN_CHAT_ACCESS";
    public static final String ACTION_KAZAN_UPDATES_ACCESS = "KAZAN_UPDATES_ACCESS";
    // Nor does an agent propose configuration: an approved version releases hooks and settings that
    // run on every machine of the organization, so only a person drafts and proposes one.
    public static final String ACTION_SKILLS_CONFIG_DRAFT = "SKILLS_CONFIG_DRAFT";
    public static final String ACTION_SKILLS_CONFIG_PROPOSE = "SKILLS_CONFIG_PROPOSE";
    // Nor does an agent assign a ticket to another agent: the assignment starts that agent's run, and
    // only a person assigns an agent through the ticket endpoints.
    public static final String ACTION_TICKET_AGENT_ASSIGNEE = "TICKET_AGENT_ASSIGNEE";
    // Nor does an agent take a role above MEMBER by its own action: the creator of an organization or a
    // board becomes its OWNER, and an accepted invitation gives the invited role, so either would let a
    // steered run raise its own rights.
    public static final String ACTION_ORGANIZATION_CREATE = "ORGANIZATION_CREATE";
    public static final String ACTION_INVITATION_DECIDE = "INVITATION_DECIDE";
    public static final String ACTION_BOARD_CREATE = "BOARD_CREATE";
    // Nor does an agent decide on agent work: a person approves or rejects a plan, starts, retries or
    // cancels a run, approves a pull request and decides a lesson or a fact, so a steered run never approves
    // its own work. The role check alone does not hold this, because an agent token reaches what a MEMBER may call.
    public static final String ACTION_AGENT_PLAN_DECIDE = "AGENT_PLAN_DECIDE";
    public static final String ACTION_AGENT_RUN_CONTROL = "AGENT_RUN_CONTROL";
    public static final String ACTION_PULL_REQUEST_APPROVE = "PULL_REQUEST_APPROVE";
    public static final String ACTION_LESSON_DECIDE = "LESSON_DECIDE";
    public static final String ACTION_FACT_DECIDE = "FACT_DECIDE";
    // Nor does an agent list an organization's facts: the list also holds proposed, retired and ended texts, which
    // an agent could state as true. An agent reads a fact by its key, which gives only the version valid today.
    public static final String ACTION_FACT_LIST = "FACT_LIST";
    // Nor does an agent manage a duty: a duty sets what an agent does every day, so a steered run could give
    // itself or another agent lasting work. Only a person manages one.
    public static final String ACTION_SKILLS_DUTY_MANAGE = "SKILLS_DUTY_MANAGE";
    // An approval from a terminal stands for the person at that terminal, so an agent's run never approves
    // the plan its own session wrote.
    public static final String ACTION_SKILLS_PLAN_SESSION_APPROVE = "SKILLS_PLAN_SESSION_APPROVE";
    // Nor does an agent set a person's GitHub login, and no agent holds one: the pull request approval
    // compares that login with the logins GitHub reports for the pull request, so it must stay the person's
    // own account as an administrator recorded it. The same name marks the refusal of an agent target.
    public static final String ACTION_MEMBER_GITHUB_LOGIN = "MEMBER_GITHUB_LOGIN";
    // Nor does an agent update a person's membership, such as the positions the person holds, and no agent's
    // membership is updated this way: the positions name the person who owns a compliance risk and approves its
    // treatment, which only a person does. The same name marks the refusal of an agent target.
    public static final String ACTION_MEMBER_UPDATE = "MEMBER_UPDATE";

    // Actions that do not apply to an agent as the target (AGT_VAL_001): its membership and status are
    // managed on the Agents page, and its role on a board stays MEMBER.
    public static final String ACTION_MEMBER_REMOVE = "MEMBER_REMOVE";
    public static final String ACTION_MEMBER_RESTORE = "MEMBER_RESTORE";
    public static final String ACTION_MEMBER_ROLE = "MEMBER_ROLE";
    public static final String ACTION_MEMBER_STATUS = "MEMBER_STATUS";
    public static final String ACTION_TICKET_REVIEWER = "TICKET_REVIEWER";
    public static final String ACTION_BOARD_ROLE = "BOARD_ROLE";
    // An invitation makes its invitee a member of another organization with the invited role, outside
    // the Agents page that manages an agent's one membership.
    public static final String ACTION_INVITATION_CREATE = "INVITATION_CREATE";

    // Audit entity type and actions.
    public static final String AUDIT_ENTITY_TYPE = "Agent";
    public static final String AUDIT_ACTION_AGENT_CREATED = "AGENT_CREATED";
    public static final String AUDIT_ACTION_AGENT_UPDATED = "AGENT_UPDATED";
    public static final String AUDIT_ACTION_AGENT_STATUS_CHANGED = "AGENT_STATUS_CHANGED";
    public static final String AUDIT_ACTION_AGENT_DELETED = "AGENT_DELETED";
    public static final String AUDIT_ACTION_AGENT_TOKEN_ISSUED = "AGENT_TOKEN_ISSUED";
    public static final String AUDIT_ACTION_AGENT_TOKEN_REVOKED = "AGENT_TOKEN_REVOKED";

    // Agent configuration paths: what an agent working in a repository reads as its instructions. A path
    // is split on the separator and compared in lower case.
    public static final String AGENT_CONFIG_PATH_SEPARATOR = "/";
    // The top-level directory that is agent configuration, with every file in it: the workflows and the
    // repository's GitHub settings.
    public static final String AGENT_CONFIG_ROOT_DIRECTORY = ".github";
    // Directories that are agent configuration at any depth, with every file in them.
    public static final Set<String> AGENT_CONFIG_DIRECTORIES = Set.of(".agents", ".claude", ".codex", ".skills");
    // File names that are agent configuration in any directory.
    public static final Set<String> AGENT_CONFIG_FILE_NAMES = Set.of("agents.md", "claude.md", "claude.local.md",
            ".mcp.json");

    // Label of the line in an agent's notice that mentions the agent's owner, who answers for the agent's work.
    public static final String NOTICE_LABEL_OWNER = "Owner";

    // Refusal of a duty notice without an id: without it, all such notices of an agent would count as one.
    public static final String DUTY_NOTICE_ID_MISSING = "A duty notice needs an id";
}
