package com.korur.oba.apps.kazan.exception;

import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for the Kazan domain (KAI).
 *
 * <p>Covers Agile Project Management: boards, sprints, tickets, backlogs, and labels, and the
 * backup sources an organization follows.</p>
 */
public enum ExceptionDomainKazanError implements ExceptionDomainError {

    // ── Security (KAZ_SEC) ───────────────────────────────────────────────────
    SEC_NOT_BOARD_MEMBER("KAZ_SEC_001", "User is not a member of this board.", ExceptionCategory.SEC),
    SEC_INSUFFICIENT_BOARD_PERMISSIONS("KAZ_SEC_002", "User does not have sufficient board permissions.", ExceptionCategory.SEC),
    SEC_CANNOT_MODIFY_OTHERS_UPDATE("KAZ_SEC_003", "Cannot edit or delete another user's update.", ExceptionCategory.SEC),
    SEC_CANNOT_MODIFY_OTHERS_MESSAGE("KAZ_SEC_004", "Cannot edit another user's message.", ExceptionCategory.SEC),
    SEC_CANNOT_MANAGE_THREAD("KAZ_SEC_005", "Only the thread's creator or an organization owner or admin can change the thread.", ExceptionCategory.SEC),
    SEC_CANNOT_PIN_MESSAGE("KAZ_SEC_006", "Only the message's author or an organization owner or admin can pin or unpin it; in a direct message or group chat only its author.", ExceptionCategory.SEC),
    SEC_CANNOT_DELETE_OTHERS_MESSAGE("KAZ_SEC_007", "Only the message's author or an organization owner or admin can delete it; in a direct message or group chat only its author.", ExceptionCategory.SEC),
    SEC_CANNOT_POST_OTHERS_UPDATE("KAZ_SEC_008", "Only the author can post their update.", ExceptionCategory.SEC),
    SEC_CANNOT_EDIT_OTHERS_SHARE("KAZ_SEC_009", "Only the author can edit or delete this pull request share.", ExceptionCategory.SEC),
    SEC_NOT_PULL_REQUEST_REVIEWER("KAZ_SEC_010", "Only a reviewer of this pull request share can approve it or withdraw the approval.", ExceptionCategory.SEC),
    SEC_CHAT_NOT_GROUP_OWNER("KAZ_SEC_014", "Only the owner of this group can do this.", ExceptionCategory.SEC),
    // A member may leave a space, but only owners and admins decide who else reads it.
    SEC_CHAT_SPACE_MEMBER_REMOVE_REFUSED("KAZ_SEC_016", "You can only remove yourself from this space.", ExceptionCategory.SEC),
    // ISO/IEC 27001 6.1.3 f: the risk owner, accountable for the risk, approves its treatment plan and accepts its residual risk; errorValues riskId names the risk.
    SEC_COMPLIANCE_RISK_NOT_OWNER("KAZ_SEC_015", "Only the owner of this risk can approve it.", ExceptionCategory.SEC),
    SEC_PULL_REQUEST_APPROVAL_REFUSED("KAZ_SEC_012", "You cannot approve this pull request. An approver needs a GitHub login on their membership and must not have opened it, pushed to it, authored a commit of it or own the agent that opened it.", ExceptionCategory.SEC),
    // KAZ_SEC_013 is retired: refusals of agent work carry KAY_AGW codes.

    // ── Validation (KAZ_VAL) ─────────────────────────────────────────────────
    VAL_SPRINT_NOT_PLANNED("KAZ_VAL_003", "Sprint must be in PLANNED status to start.", ExceptionCategory.VAL),
    VAL_SPRINT_NOT_ACTIVE("KAZ_VAL_004", "Sprint must be in ACTIVE status to complete.", ExceptionCategory.VAL),
    VAL_TICKET_PLACEMENT("KAZ_VAL_005", "Either a sprint or backlog must be provided. Provide only sprint or backlog.", ExceptionCategory.VAL),
    VAL_CANNOT_DELETE_OWNER("KAZ_VAL_006", "Cannot remove the board owner.", ExceptionCategory.VAL),
    VAL_SPRINT_ALREADY_LINKED("KAZ_VAL_007", "Sprint is already linked to this board.", ExceptionCategory.VAL),
    VAL_SPRINT_NOT_LINKABLE("KAZ_VAL_008", "Sprint is not linkable to this board. Provided board should be parent, child or sibling to the sprint's current boards.", ExceptionCategory.VAL),
    VAL_CANNOT_EDIT_OTHERS_COMMENT("KAZ_VAL_009", "Cannot edit another user's comment.", ExceptionCategory.VAL),
    VAL_TICKET_ORDER("KAZ_VAL_010", "New ticket order must be greater or less than to the previous ticket order.", ExceptionCategory.VAL),
    VAL_SPRINT_TICKET_ACTION_REQUIRED("KAZ_VAL_011", "Sprint has tickets. A ticket action (MOVE_TO_BACKLOG, MOVE_TO_SPRINT, DELETE) is required.", ExceptionCategory.VAL),
    VAL_SPRINT_TARGET_SPRINT_REQUIRED("KAZ_VAL_012", "Target sprint ID is required when ticket action is MOVE_TO_SPRINT.", ExceptionCategory.VAL),
    VAL_SPRINT_TARGET_SPRINT_SAME_BOARD("KAZ_VAL_013", "Target sprint must belong to the same board.", ExceptionCategory.VAL),
    VAL_SPRINT_NOT_DELETED("KAZ_VAL_014", "Sprint is not deleted and cannot be restored.", ExceptionCategory.VAL),
    VAL_BOARD_DELETE_TICKET_ACTION_REQUIRED("KAZ_VAL_015", "Board has tickets. Specify ticketAction (MOVE or DELETE).", ExceptionCategory.VAL),
    VAL_BOARD_DELETE_TARGET_BOARD_REQUIRED("KAZ_VAL_016", "targetBoardId is required when ticketAction is MOVE.", ExceptionCategory.VAL),
    VAL_BOARD_DELETE_CHILD_ACTION_REQUIRED("KAZ_VAL_017", "Board has child boards. Specify childBoardAction (PROMOTE, MOVE, or DELETE).", ExceptionCategory.VAL),
    VAL_BOARD_DELETE_NEW_PARENT_REQUIRED("KAZ_VAL_018", "newParentBoardId is required when childBoardAction is MOVE.", ExceptionCategory.VAL),
    VAL_BOARD_DELETE_CIRCULAR_PARENT("KAZ_VAL_019", "New parent board cannot be a descendant of the board being deleted.", ExceptionCategory.VAL),
    VAL_BOARD_NOT_DELETED("KAZ_VAL_020", "Board is not deleted and cannot be restored.", ExceptionCategory.VAL),
    VAL_TICKET_NOT_DELETED("KAZ_VAL_021", "Ticket is not deleted and cannot be restored.", ExceptionCategory.VAL),
    VAL_TICKET_BOARD_DELETED("KAZ_VAL_022", "Cannot restore ticket because the parent board is deleted.", ExceptionCategory.VAL),
    VAL_TICKET_BOARD_MISMATCH("KAZ_VAL_023", "Ticket does not belong to the specified board.", ExceptionCategory.VAL),
    VAL_BOARD_CIRCULAR_PARENT("KAZ_VAL_024", "Cannot set parent: target parent is a descendant of this board.", ExceptionCategory.VAL),
    VAL_BULK_MOVE_DELETE_NOT_ALLOWED("KAZ_VAL_025", "DELETE action is not allowed for bulk move. Use MOVE_TO_BACKLOG or MOVE_TO_SPRINT.", ExceptionCategory.VAL),
    VAL_SPRINT_TARGET_SPRINT_SELF_REFERENCE("KAZ_VAL_026", "Target sprint cannot be the same as the sprint being completed.", ExceptionCategory.VAL),
    VAL_BOARD_DELETE_TARGET_SPRINT_BOARD_MISMATCH("KAZ_VAL_027", "Target sprint does not belong to the target board.", ExceptionCategory.VAL),
    VAL_BULK_MOVE_TICKETS_NOT_FOUND("KAZ_VAL_028", "Some tickets in the bulk move request were not found.", ExceptionCategory.VAL),
    VAL_MILESTONE_NOT_DELETED("KAZ_VAL_029", "Milestone is not deleted and cannot be restored.", ExceptionCategory.VAL),
    VAL_MILESTONE_START_AFTER_TARGET("KAZ_VAL_030", "Milestone start date must be on or before its target date.", ExceptionCategory.VAL),
    VAL_MILESTONE_NOT_LINKABLE("KAZ_VAL_031", "Milestone is not linkable to this ticket. The milestone's board must be the ticket's board or its parent, child or sibling.", ExceptionCategory.VAL),
    VAL_ROADMAP_FROM_AFTER_TO("KAZ_VAL_032", "Roadmap 'from' date must be on or before the 'to' date.", ExceptionCategory.VAL),
    VAL_MILESTONE_DEPENDENCY_SELF("KAZ_VAL_033", "A milestone cannot depend on itself.", ExceptionCategory.VAL),
    VAL_MILESTONE_DEPENDENCY_CYCLE("KAZ_VAL_034", "This dependency would create a cycle: the other milestone already depends on this one, directly or through others.", ExceptionCategory.VAL),
    VAL_MILESTONE_DEPENDENCY_NOT_RELATED("KAZ_VAL_035", "Milestones can only depend on milestones of the same board or its parent, child or sibling.", ExceptionCategory.VAL),
    VAL_DAILY_UPDATE_DUPLICATE_TICKET("KAZ_VAL_036", "A ticket can appear only once in an update.", ExceptionCategory.VAL),
    VAL_DAILY_UPDATE_FROM_AFTER_TO("KAZ_VAL_038", "Update 'from' date must be on or before the 'to' date.", ExceptionCategory.VAL),
    VAL_DAILY_UPDATE_REPORT_DATE_IN_FUTURE("KAZ_VAL_039", "The date cannot be in the future.", ExceptionCategory.VAL),
    VAL_SPRINT_RECURRENCE_DATES_INVALID("KAZ_VAL_040", "A repeating sprint needs a start and an end date at 00:00 UTC, 1 to 365 days apart.", ExceptionCategory.VAL),
    VAL_SPRINT_RECURRENCE_DAYS_BEFORE_INVALID("KAZ_VAL_041", "Days before must be set, from 1 to the sprint length minus 1, when the next sprint is created before the end date.", ExceptionCategory.VAL),
    VAL_SPRINT_RECURRENCE_SPRINT_COMPLETED("KAZ_VAL_042", "A completed sprint cannot repeat.", ExceptionCategory.VAL),
    VAL_CHAT_MESSAGE_INVALID("KAZ_VAL_043", "A message needs text or an attachment and allows at most 2000 characters, 20 mentions, 10 ticket references and 10 files.", ExceptionCategory.VAL),
    VAL_CHAT_MENTION_NOT_MEMBER("KAZ_VAL_044", "Only members who can read this conversation can be mentioned.", ExceptionCategory.VAL),
    VAL_CHAT_REPLY_OUTSIDE_CONVERSATION("KAZ_VAL_045", "A reply must target a message in the same channel or thread.", ExceptionCategory.VAL),
    VAL_CHAT_REACTION_INVALID("KAZ_VAL_046", "A message allows at most 20 different reactions of one emoji each.", ExceptionCategory.VAL),
    VAL_CHAT_DAILY_UPDATE_MESSAGE_READ_ONLY("KAZ_VAL_047", "Edit or delete a daily update from its own actions.", ExceptionCategory.VAL),
    VAL_CHAT_PIN_LIMIT_REACHED("KAZ_VAL_048", "This channel already has 50 pinned messages.", ExceptionCategory.VAL),
    VAL_CHAT_CURSOR_CONFLICT("KAZ_VAL_049", "Use only one of before, after or around.", ExceptionCategory.VAL),
    VAL_CHAT_THREAD_INVALID("KAZ_VAL_050", "A thread starts on a live channel message and archives after 60, 1440, 4320 or 10080 minutes.", ExceptionCategory.VAL),
    VAL_CHAT_DAILY_UPDATE_CHANNEL("KAZ_VAL_054", "A daily update can be posted only in the daily updates channel.", ExceptionCategory.VAL),
    VAL_PULL_REQUEST_SHARE_INVALID("KAZ_VAL_055", "A pull request share allows a note of at most 500 characters and up to 10 different reviewers, who are active members, admins or owners of the organization and not the author, and up to 10 different related tickets. A search allows at most 100 characters and pages start at 1.", ExceptionCategory.VAL),
    VAL_PULL_REQUEST_CHANNEL_ABSENT("KAZ_VAL_056", "This organization has no pull requests channel. Set a channel's purpose to Pull requests first.", ExceptionCategory.VAL),
    VAL_SUB_TICKET_IDS_WITHOUT_SELECTED("KAZ_VAL_057", "subTicketIds is only allowed with subTicketMode SELECTED.", ExceptionCategory.VAL),
    VAL_SUB_TICKET_NOT_DESCENDANT("KAZ_VAL_058", "Every listed sub-ticket must be a moved ticket or a sub-ticket, at any depth, of one.", ExceptionCategory.VAL),
    VAL_SUB_TICKET_BOARD_CHANGE("KAZ_VAL_059", "A sub-ticket cannot move to another board without its parent. Detach it first.", ExceptionCategory.VAL),
    VAL_SPRINT_SERIES_NAME_INVALID("KAZ_VAL_060", "A sprint in a series is named after its series. Change the series name, 1 to 240 characters, from an unfinished sprint of the series.", ExceptionCategory.VAL),
    VAL_SPRINT_NEXT_SPRINT_UNAVAILABLE("KAZ_VAL_061", "Only a sprint of a repeating series with a board can move its unfinished tickets to the next sprint.", ExceptionCategory.VAL),
    VAL_TICKET_BACKLOG_STATUS("KAZ_VAL_062", "A ticket in the backlog can only be To Do. Move it to a sprint first, then change its status.", ExceptionCategory.VAL),
    VAL_INCIDENT_CLOSE_REQUIRES_RCA("KAZ_VAL_063", "An incident can only be set to Done once its root cause analysis (RCA) and lessons learned are filled in.", ExceptionCategory.VAL),
    VAL_CHAT_DIRECT_INVALID("KAZ_VAL_064", "A direct message is with one other person; a group has 2 to 31 other people, all active members with access to Operate, and a name of at most 80 characters.", ExceptionCategory.VAL),
    VAL_CHAT_DIRECT_NOT_ALLOWED("KAZ_VAL_065", "This is not available in direct messages.", ExceptionCategory.VAL),
    VAL_CHAT_SYSTEM_MESSAGE_READ_ONLY("KAZ_VAL_066", "This message cannot be changed.", ExceptionCategory.VAL),

    // A Statement of Applicability must justify every excluded requirement.
    VAL_COMPLIANCE_JUSTIFICATION_REQUIRED("KAZ_VAL_067", "A requirement that does not apply needs a justification.", ExceptionCategory.VAL),

    // A control may link only requirements that exist, so an unknown requirement id is refused.
    VAL_COMPLIANCE_REQUIREMENT_NOT_FOUND("KAZ_VAL_068", "One or more requirements do not exist.", ExceptionCategory.VAL),

    // KAZ_VAL_069 is retired: a risk's approval is no longer typed by a client but given by its owner.

    // Accepting a risk is a management decision that must be justified.
    VAL_COMPLIANCE_RISK_ACCEPTANCE_JUSTIFICATION_REQUIRED("KAZ_VAL_070", "A risk treated by acceptance needs an acceptance justification.", ExceptionCategory.VAL),

    // A risk may only point at live vulnerabilities of its own organization.
    VAL_COMPLIANCE_RISK_VULNERABILITY_NOT_FOUND("KAZ_VAL_071", "Every vulnerability must be a live vulnerability of this organization.", ExceptionCategory.VAL),

    // A link may only point at assets of its own organization.
    VAL_COMPLIANCE_ASSET_NOT_FOUND("KAZ_VAL_072", "Every asset must be an asset of this organization.", ExceptionCategory.VAL),

    // A retired asset keeps the reason it left the inventory; an active one has none.
    VAL_COMPLIANCE_ASSET_RETIREMENT_INCONSISTENT("KAZ_VAL_073", "A retired asset needs a retirement reason; an active asset has none.", ExceptionCategory.VAL),

    // Evidence must point at exactly the record of its type, so an auditor can follow it.
    VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID("KAZ_VAL_074", "Evidence needs exactly the source of its type, of this organization; a file has none.", ExceptionCategory.VAL),

    // Evidence cannot expire before it was collected.
    VAL_COMPLIANCE_EVIDENCE_VALIDITY_INVALID("KAZ_VAL_075", "Valid until must not be before the collection date.", ExceptionCategory.VAL),

    // A link may only point at controls of its own organization.
    VAL_COMPLIANCE_CONTROL_NOT_FOUND("KAZ_VAL_076", "Every control must be a control of this organization.", ExceptionCategory.VAL),
    VAL_COMPLIANCE_ASSET_REVIEW_INCOMPLETE("KAZ_VAL_077", "An asset in scope needs an owner, confidentiality, integrity and availability.", ExceptionCategory.VAL),
    VAL_COMPLIANCE_ASSET_REVIEW_PARENT_INVALID("KAZ_VAL_078", "Link the assets to a keyed, active asset that is not itself part of another asset and not one of the assets being linked.", ExceptionCategory.VAL),
    VAL_COMPLIANCE_ASSET_REVIEW_NOTE_REQUIRED("KAZ_VAL_079", "Give a reason for ignoring the assets.", ExceptionCategory.VAL),

    // Risks and controls attach only to inventory assets, so a find waiting for review, a part or an ignored find is no target.
    VAL_COMPLIANCE_ASSET_NOT_KEYED("KAZ_VAL_080", "Link only assets of the inventory: hand-made assets or finds reviewed as in scope.", ExceptionCategory.VAL),

    // A vulnerability, a drill or a playbook may only name a live runbook of its own organization.
    VAL_RUNBOOK_NOT_FOUND("KAZ_VAL_081", "The runbook must be a runbook of this organization.", ExceptionCategory.VAL),

    // A DRILL ticket names the kind of test it is; the type decides what else the drill needs.
    VAL_TICKET_DRILL_REQUIRED("KAZ_VAL_084", "A Drill ticket needs a drill type.", ExceptionCategory.VAL),

    // Drill details describe a drill only, so another type carries none of them.
    VAL_TICKET_DRILL_NOT_ALLOWED("KAZ_VAL_085", "Only a Drill ticket has drill details.", ExceptionCategory.VAL),

    // A vulnerability names only active inventory assets of its own organization; one linked before it was retired stays.
    VAL_VULNERABILITY_ASSET_NOT_LINKABLE("KAZ_VAL_086", "Link only active inventory assets of this organization.", ExceptionCategory.VAL),
    // A backup source is read in Azure through its asset, so it can follow only an active asset of the kind its system backs up.
    VAL_BACKUP_SOURCE_ASSET_NOT_FOLLOWABLE("KAZ_VAL_089", "Follow only an active asset of this organization of the kind the backup reads, such as a discovered PostgreSQL server. Run asset discovery first if it is missing.", ExceptionCategory.VAL),
    // A ticket may only implement a control of its own organization, so the work behind a control never points at a foreign record.
    VAL_TICKET_CONTROL_NOT_FOUND("KAZ_VAL_090", "The control must be a control of this organization.", ExceptionCategory.VAL),

    // Drill evidence proves that a drill was run, so it must cite a drill ticket the person can see in the organization.
    VAL_COMPLIANCE_EVIDENCE_DRILL_TICKET_INVALID("KAZ_VAL_087", "Drill evidence must cite a Drill ticket of this organization.", ExceptionCategory.VAL),

    // A drill is proven by DRILL evidence only, so a drill ticket is never cited as plain ticket evidence beside it.
    VAL_COMPLIANCE_EVIDENCE_TICKET_IS_DRILL("KAZ_VAL_091", "This ticket is a drill. Record it as Drill evidence instead.", ExceptionCategory.VAL),

    // Drill evidence proves the control the drill ticket exercises, so it must list that control; it may add others.
    VAL_COMPLIANCE_EVIDENCE_DRILL_CONTROL_MISSING("KAZ_VAL_092", "Drill evidence must include the control of its drill ticket.", ExceptionCategory.VAL),

    // The drill type decides what the drill needs: a procedure test its runbook, a response exercise its playbook, a chaos experiment its five experiment fields.
    VAL_TICKET_DRILL_FIELDS_REQUIRED("KAZ_VAL_093", "This drill type needs more fields: a procedure test its runbook, a response exercise its playbook, a chaos experiment its hypothesis, scope, allowed faults, abort conditions and rollback.", ExceptionCategory.VAL),

    // The drill type decides what the drill may carry, so a field of another type is refused rather than dropped.
    VAL_TICKET_DRILL_FIELDS_NOT_ALLOWED("KAZ_VAL_094", "This drill type does not take these fields: a runbook only on a procedure test, a playbook only on a response exercise or a chaos experiment, the experiment fields only on a chaos experiment.", ExceptionCategory.VAL),

    // An incident, a drill or an alert route may only name a live playbook of its own organization, and a playbook only live runbooks of it; errorValues playbookId or runbookIds say which link failed.
    VAL_PLAYBOOK_NOT_FOUND("KAZ_VAL_095", "The playbook, and every runbook it lists, must be a live one of this organization.", ExceptionCategory.VAL),

    // Only an incident is worked by a playbook; a drill names its playbook in its drill details.
    VAL_TICKET_PLAYBOOK_NOT_ALLOWED("KAZ_VAL_096", "Only an Incident ticket has a playbook. A response exercise names its playbook in its drill details.", ExceptionCategory.VAL),

    // A review records a meeting that took place, so its day cannot lie in the future; errorValues reviewedOn names the day.
    VAL_COMPLIANCE_RISK_REVIEW_DATE_IN_FUTURE("KAZ_VAL_097", "The review date must not be in the future.", ExceptionCategory.VAL),

    // Risks are reassessed at planned intervals, so the next review lies after the review and at most 24 months after it; errorValues nextReviewOn names the day.
    VAL_COMPLIANCE_RISK_NEXT_REVIEW_OUT_OF_RANGE("KAZ_VAL_098", "The next review must be after the review date and at most 24 months after it.", ExceptionCategory.VAL),

    // Only people who are members of the organization review its risks, never an agent; errorValues reviewerIds lists the users who are not.
    VAL_COMPLIANCE_RISK_REVIEWER_NOT_MEMBER("KAZ_VAL_099", "Every reviewer must be a person who is an active member of this organization.", ExceptionCategory.VAL),

    // The owner of a risk approves its treatment and accepts its residual risk, so it is a person who is a member of the organization, never an agent; errorValues ownerId names the user.
    VAL_COMPLIANCE_RISK_OWNER_NOT_MEMBER("KAZ_VAL_100", "The risk owner must be a person who is an active member of this organization.", ExceptionCategory.VAL),

    // KAZ_VAL_101 is retired: a recorded review no longer approves a risk, its owner does (KAZ_VAL_109).

    // ISO/IEC 27001 9.2: internal auditors are objective and impartial, so a member who holds INTERNAL_AUDITOR does not own a risk the audit covers; errorValues ownerId names the user.
    VAL_COMPLIANCE_RISK_OWNER_INTERNAL_AUDITOR("KAZ_VAL_102", "An internal auditor cannot own a risk.", ExceptionCategory.VAL),

    // KAZ_VAL_103 is retired: a recorded review no longer approves a risk, and an internal auditor owns none (KAZ_VAL_102).

    // A ticket may only name a live vulnerability of its own organization as the one it fixes; errorValues vulnerabilityId names it.
    VAL_TICKET_VULNERABILITY_NOT_FOUND("KAZ_VAL_104", "The vulnerability must be a live vulnerability of this organization.", ExceptionCategory.VAL),

    // ISO/IEC 27001 A.5.9: the owner of an asset is accountable for its protection, so it is a person who is a member of the organization, never an agent; errorValues ownerId names the user.
    VAL_COMPLIANCE_ASSET_OWNER_NOT_MEMBER("KAZ_VAL_105", "The asset owner must be a person who is an active member of this organization.", ExceptionCategory.VAL),

    // A runbook implements only controls of its own organization, so a procedure never points at a foreign control; errorValues controlIds names the refused IDs.
    VAL_RUNBOOK_CONTROL_NOT_FOUND("KAZ_VAL_106", "Every control must be a control of this organization.", ExceptionCategory.VAL),

    // A runbook acts only on active inventory assets of its own organization, so an auditor finds every system a procedure touches in the inventory; errorValues assetIds names the refused IDs.
    VAL_RUNBOOK_ASSET_NOT_LINKABLE("KAZ_VAL_107", "Link only active inventory assets of this organization.", ExceptionCategory.VAL),

    // A playbook implements only controls of its own organization, so an incident response never points at a foreign control; errorValues controlIds names the refused IDs.
    VAL_PLAYBOOK_CONTROL_NOT_FOUND("KAZ_VAL_108", "Every control must be a control of this organization.", ExceptionCategory.VAL),
    // ISO/IEC 27001 6.1.3 f: the risk owner approves the treatment plan and accepts the residual risk, so a review recorded by an admin cannot do it; errorValues outcome names the refused outcome.
    VAL_COMPLIANCE_RISK_REVIEW_OUTCOME_RESERVED_FOR_OWNER("KAZ_VAL_109", "Only the risk owner approves a risk or accepts its residual risk, with the approve action; a recorded review is CHANGED or NO_CHANGE.", ExceptionCategory.VAL),
    // ISO/IEC 27001 A.5.19 to A.5.22: an asset names the supplier that provides it, and Otak holds the suppliers, so the link names a SUPPLIER relation of the organization; errorValues supplierId names the refused relation.
    VAL_COMPLIANCE_ASSET_SUPPLIER_NOT_SUPPLIER("KAZ_VAL_110", "The supplier must be a supplier relation of this organization in the Relations app.", ExceptionCategory.VAL),
    // ISO/IEC 27001 5.2 and A.5.1: a policy is owned by someone accountable for it, so its owner is a person who is a member of the organization, never an agent; errorValues ownerId names the user.
    VAL_COMPLIANCE_POLICY_OWNER_NOT_MEMBER("KAZ_VAL_111", "The policy owner must be a person who is an active member of this organization.", ExceptionCategory.VAL),
    // A voice channel is a place to talk, so it never takes a purpose that posts messages into it, such as the daily update cards.
    VAL_CHAT_VOICE_PURPOSE("KAZ_VAL_112", "A voice channel has the General purpose.", ExceptionCategory.VAL),
    // A voice channel holds no messages, so every message, thread, reaction, pin and typing signal is refused there.
    VAL_CHAT_CHANNEL_NOT_TEXT("KAZ_VAL_113", "This is available only in a text channel.", ExceptionCategory.VAL),
    // Only a voice channel has a room to talk in, so joining any other channel is refused.
    VAL_CHAT_CHANNEL_NOT_VOICE("KAZ_VAL_114", "This is available only in a voice channel.", ExceptionCategory.VAL),
    // A drill carries its drill details, an incident its response and an expiration its reminders, so none turns into another type and no other ticket becomes one.
    VAL_TICKET_KIND_FIXED("KAZ_VAL_115", "A Drill, Incident or Expiration ticket keeps its type, and no other ticket becomes one. Create a new ticket of that type instead.", ExceptionCategory.VAL),
    // An expiration ticket is worked and reminded by its expiry, so it cannot exist without its expiration type, expiry date and first reminder.
    VAL_TICKET_EXPIRATION_REQUIRED("KAZ_VAL_116", "An Expiration ticket needs its expiration details: type, expiry date and first reminder.", ExceptionCategory.VAL),
    // Only an expiration ticket is reminded of an expiry, so no other ticket carries expiration details.
    VAL_TICKET_EXPIRATION_NOT_ALLOWED("KAZ_VAL_117", "Only an Expiration ticket takes expiration details.", ExceptionCategory.VAL),
    // The asset that expires is one an auditor finds in the organization's inventory, so a renewal never points at a foreign, retired or unreviewed asset.
    VAL_TICKET_EXPIRATION_ASSET_NOT_FOUND("KAZ_VAL_118", "The asset must be an active inventory asset of this organization.", ExceptionCategory.VAL),
    // Only an expiration ticket is reminded of an expiry, so asking another ticket for its reminders is a mistake of the caller.
    VAL_TICKET_NOT_EXPIRATION("KAZ_VAL_119", "Only an Expiration ticket has expiry reminders.", ExceptionCategory.VAL),
    // A general channel is read through its space, so it goes only into a live space of its own organization; a purpose channel is read by every member and goes into none.
    VAL_CHAT_CHANNEL_SPACE_MISMATCH("KAZ_VAL_125", "Only a General channel goes into a space, the space must be a chat space of this organization, and a channel does not change between General and another purpose.", ExceptionCategory.VAL),
    // A channel is listed under a section of the space it is read through, so a section of another space would show it to the wrong readers.
    VAL_CHAT_CHANNEL_GROUP_SPACE_MISMATCH("KAZ_VAL_126", "The section is not in the channel's space; a channel goes only into a section of its own space, and a channel without a space into none.", ExceptionCategory.VAL),
    // An update with a version states the whole channel, so a General channel that leaves out its space would be placed by guesswork.
    VAL_CHAT_CHANNEL_SPACE_REQUIRED("KAZ_VAL_127", "A General channel updated with a version must name its space.", ExceptionCategory.VAL),
    // A space list an admin cannot scan at a glance stops helping anyone find a channel.
    VAL_CHAT_SPACE_LIMIT_REACHED("KAZ_VAL_121", "Space limit reached: an organization has at most 50 chat spaces.", ExceptionCategory.VAL),
    // Only someone who belongs to the organization and may open Chat can be named on one of its spaces.
    VAL_CHAT_SPACE_MEMBER_INVALID("KAZ_VAL_122", "A space member must be an active member of this organization.", ExceptionCategory.VAL),
    // Readers of a space are listed through its groups, so an admin must still be able to see them all at once.
    VAL_CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED("KAZ_VAL_123", "Group limit reached: a space carries at most 50 organization groups.", ExceptionCategory.VAL),
    // A channel column with more sections than anyone scans stops helping people find a channel.
    VAL_CHAT_SPACE_GROUP_LIMIT_REACHED("KAZ_VAL_124", "Section limit reached: a space has at most 50 sections.", ExceptionCategory.VAL),

    VAL_DRILL_CLOSE_REQUIRES_OUTCOME("KAZ_VAL_120", "A drill can only be set to Done once its outcome is recorded.", ExceptionCategory.VAL),

    // ── Not Found (KAZ_NOT) ──────────────────────────────────────────────────
    NOT_BOARD_FOUND("KAZ_NOT_001", "Board not found.", ExceptionCategory.NOT),
    NOT_BOARD_MEMBER_FOUND("KAZ_NOT_002", "Board member not found.", ExceptionCategory.NOT),
    NOT_SPRINT_FOUND("KAZ_NOT_003", "Sprint not found.", ExceptionCategory.NOT),
    NOT_TICKET_FOUND("KAZ_NOT_004", "Ticket not found.", ExceptionCategory.NOT),
    NOT_BACKLOG_FOUND("KAZ_NOT_005", "Backlog not found.", ExceptionCategory.NOT),
    NOT_PROJECT_FOUND("KAZ_NOT_006", "Project not found.", ExceptionCategory.NOT),
    NOT_COMMENT_FOUND("KAZ_NOT_007", "Comment not found.", ExceptionCategory.NOT),
    NOT_LABEL_FOUND("KAZ_NOT_008", "Label not found.", ExceptionCategory.NOT),
    NOT_MILESTONE_FOUND("KAZ_NOT_009", "Milestone not found.", ExceptionCategory.NOT),
    NOT_MILESTONE_DEPENDENCY_FOUND("KAZ_NOT_010", "Milestone dependency not found.", ExceptionCategory.NOT),
    NOT_DAILY_UPDATE_FOUND("KAZ_NOT_011", "Update not found.", ExceptionCategory.NOT),
    NOT_ALERT_ROUTE_FOUND("KAZ_NOT_012", "Alert route not found.", ExceptionCategory.NOT),
    NOT_CHAT_MESSAGE_FOUND("KAZ_NOT_013", "Message not found.", ExceptionCategory.NOT),
    NOT_CHAT_THREAD_FOUND("KAZ_NOT_014", "Thread not found.", ExceptionCategory.NOT),
    NOT_CHAT_CHANNEL_FOUND("KAZ_NOT_015", "Channel not found.", ExceptionCategory.NOT),
    NOT_GITHUB_NOT_CONFIGURED("KAZ_NOT_016", "GitHub is not connected for this organization.", ExceptionCategory.NOT),
    NOT_GITHUB_REPOSITORY_FOUND("KAZ_NOT_017", "GitHub repository not found.", ExceptionCategory.NOT),
    NOT_GITHUB_PULL_REQUEST_FOUND("KAZ_NOT_018", "Pull request not found on GitHub.", ExceptionCategory.NOT),
    NOT_PULL_REQUEST_SHARE_FOUND("KAZ_NOT_019", "Pull request share not found.", ExceptionCategory.NOT),
    NOT_CONTROL_FOUND("KAZ_NOT_020", "Compliance control not found.", ExceptionCategory.NOT),
    NOT_VULNERABILITY_FOUND("KAZ_NOT_021", "Vulnerability not found.", ExceptionCategory.NOT),
    // KAZ_NOT_022 is retired: refusals of agent work carry KAY_AGW codes.
    NOT_BACKUP_SOURCE_FOUND("KAZ_NOT_023", "Backup source not found.", ExceptionCategory.NOT),

    // A requirement ID that matches no seeded requirement.
    NOT_COMPLIANCE_REQUIREMENT_FOUND("KAZ_NOT_024", "Compliance requirement not found.", ExceptionCategory.NOT),

    // A framework key that matches no seeded framework.
    NOT_COMPLIANCE_FRAMEWORK_FOUND("KAZ_NOT_025", "Compliance framework not found.", ExceptionCategory.NOT),

    // A risk ID that matches no live risk of the organization.
    NOT_COMPLIANCE_RISK_FOUND("KAZ_NOT_026", "Compliance risk not found.", ExceptionCategory.NOT),

    // An asset ID that matches no asset of the organization.
    NOT_COMPLIANCE_ASSET_FOUND("KAZ_NOT_027", "Compliance asset not found.", ExceptionCategory.NOT),

    // An evidence ID that matches no live evidence of the organization.
    NOT_COMPLIANCE_EVIDENCE_FOUND("KAZ_NOT_028", "Compliance evidence not found.", ExceptionCategory.NOT),
    NOT_COMPLIANCE_DISCOVERED_ASSET_FOUND("KAZ_NOT_029", "Every asset of a review must be a discovered asset of this organization.", ExceptionCategory.NOT),

    // A policy ID that matches no live policy of the organization.
    NOT_COMPLIANCE_POLICY_FOUND("KAZ_NOT_030", "Compliance policy not found.", ExceptionCategory.NOT),
    // A backup vault that is no longer followed, because its last live source was removed meanwhile.
    NOT_BACKUP_VAULT_FOUND("KAZ_NOT_031", "Backup vault not found.", ExceptionCategory.NOT),

    // A runbook ID that matches no live runbook of the organization.
    NOT_RUNBOOK_FOUND("KAZ_NOT_032", "Runbook not found.", ExceptionCategory.NOT),

    // A playbook ID that matches no live playbook of the organization.
    NOT_PLAYBOOK_FOUND("KAZ_NOT_033", "Playbook not found.", ExceptionCategory.NOT),

    // A space ID that matches no live space of the organization, or a space the caller does not read.
    NOT_CHAT_SPACE_FOUND("KAZ_NOT_034", "Space not found.", ExceptionCategory.NOT),
    // Only a group assigned to the space can be taken off it.
    NOT_CHAT_SPACE_ORGANIZATION_GROUP_FOUND("KAZ_NOT_035", "Organization group not assigned to this space.", ExceptionCategory.NOT),
    // A section ID that matches no live section of the organization's spaces.
    NOT_CHAT_SPACE_GROUP_FOUND("KAZ_NOT_036", "Space section not found.", ExceptionCategory.NOT),

    // ── State (KAZ_STA) ─────────────────────────────────────────────────────
    STA_SPRINT_ALREADY_COMPLETED("KAZ_STA_001", "Sprint is already completed.", ExceptionCategory.STA),
    STA_SPRINT_ALREADY_ACTIVE("KAZ_STA_002", "Sprint is already active.", ExceptionCategory.STA),
    STA_BOARD_MEMBER_ALREADY_EXISTS("KAZ_STA_003", "User is already a member of this board.", ExceptionCategory.STA),
    STA_ACTIVE_SPRINT_EXISTS("KAZ_STA_004", "Board already has an active sprint.", ExceptionCategory.STA),
    STA_TICKET_KEY_DUPLICATE("KAZ_STA_005", "A ticket with this key already exists.", ExceptionCategory.STA),
    STA_LABEL_NAME_DUPLICATE("KAZ_STA_006", "A label with this name already exists on this board.", ExceptionCategory.STA),
    STA_BOARD_PREFIX_DUPLICATE("KAZ_STA_007", "A board with this prefix already exists.", ExceptionCategory.STA),
    STA_BOARD_ALREADY_CHILD("KAZ_STA_008", "Board is already a child of the specified parent.", ExceptionCategory.STA),
    STA_MILESTONE_ALREADY_CLOSED("KAZ_STA_009", "Milestone is already closed.", ExceptionCategory.STA),
    STA_MILESTONE_ALREADY_OPEN("KAZ_STA_010", "Milestone is already open.", ExceptionCategory.STA),
    STA_SPRINT_RECURRENCE_SPRINT_COMPLETED_DURING_SAVE("KAZ_STA_011", "The sprint was completed while the repeat settings were being saved. Reload the board and change the settings of the current sprint.", ExceptionCategory.STA),
    STA_ALERT_ROUTE_SYSTEM_DUPLICATE("KAZ_STA_012", "This system already has a board.", ExceptionCategory.STA),
    STA_CHAT_THREAD_EXISTS("KAZ_STA_013", "This message already has a thread.", ExceptionCategory.STA),
    STA_CHAT_THREAD_CLOSED("KAZ_STA_014", "This thread is closed.", ExceptionCategory.STA),
    STA_CHAT_DAILY_UPDATE_POSTED("KAZ_STA_015", "This update is already in the chat.", ExceptionCategory.STA),
    STA_CHAT_PURPOSE_TAKEN("KAZ_STA_016", "Another channel already has this purpose. Delete that channel first.", ExceptionCategory.STA),
    STA_SLUG_TAKEN("KAZ_STA_017", "Another item took this name a moment ago. Try again.", ExceptionCategory.STA),
    STA_BOARD_IN_OTHER_SPRINT_SERIES("KAZ_STA_018", "This board already belongs to another repeating sprint series. Turn that series off or unlink the board from its sprint first.", ExceptionCategory.STA),
    STA_BOARD_MEMBER_NOT_IN_ORGANIZATION("KAZ_STA_019", "This user is not a member of the board's organization.", ExceptionCategory.STA),
    STA_CONTROL_NAME_DUPLICATE("KAZ_STA_020", "This organization already has a compliance control with this name.", ExceptionCategory.STA),
    // KAZ_STA_021 to KAZ_STA_023 are retired: refusals of agent work carry KAY_AGW codes.
    STA_BACKUP_SOURCE_RESOURCE_DUPLICATE("KAZ_STA_024", "This organization already follows the backups of this resource.", ExceptionCategory.STA),
    STA_BACKUP_SOURCE_NAME_DUPLICATE("KAZ_STA_025", "This organization already has a backup source with this name.", ExceptionCategory.STA),

    // Deleting an asset would leave its risks without the asset they were assessed on.
    STA_COMPLIANCE_ASSET_HAS_RISKS("KAZ_STA_026", "Risks are linked to this asset. Unlink them first, or retire the asset instead.", ExceptionCategory.STA),
    // A write of a compliance control names the version it read; another stored version means someone changed it since.
    STA_COMPLIANCE_CONTROL_VERSION_OUTDATED("KAZ_STA_031", "The control was changed meanwhile; reload it and apply your change again.", ExceptionCategory.STA),
    // A write of a compliance asset names the version it read; another stored version means someone changed it since.
    STA_COMPLIANCE_ASSET_VERSION_OUTDATED("KAZ_STA_032", "The asset was changed meanwhile; reload it and apply your change again.", ExceptionCategory.STA),
    // A write of a compliance risk or its links names the version it read; another stored version means someone changed it since.
    STA_COMPLIANCE_RISK_VERSION_OUTDATED("KAZ_STA_033", "The risk was changed meanwhile; reload it and apply your change again.", ExceptionCategory.STA),
    // A write of a compliance evidence item or its controls names the version it read; another stored version means someone changed it since.
    STA_COMPLIANCE_EVIDENCE_VERSION_OUTDATED("KAZ_STA_034", "The evidence was changed meanwhile; reload it and apply your change again.", ExceptionCategory.STA),

    // Deleting the source would hide runs that live compliance evidence still cites as proof of a control.
    STA_BACKUP_SOURCE_HAS_EVIDENCE("KAZ_STA_027", "Compliance evidence refers to runs of this backup source. Delete or change that evidence first.", ExceptionCategory.STA),
    STA_COMPLIANCE_ASSET_REVIEW_HAS_RISKS("KAZ_STA_028", "Risks are linked to an asset of this review. Move them to another asset before linking it, ignoring it or setting it back to new.", ExceptionCategory.STA),
    STA_COMPLIANCE_DISCOVERY_RUNNING("KAZ_STA_029", "A sync of every discovery source is already running. Try again in a few minutes.", ExceptionCategory.STA),
    STA_COMPLIANCE_ASSET_DISCOVERED("KAZ_STA_030", "This asset was found in Azure or GitHub, so it cannot be deleted. Review it as ignored instead.", ExceptionCategory.STA),
    // A write of a compliance policy or its controls names the version it read; another stored version means someone changed it since.
    STA_COMPLIANCE_POLICY_VERSION_OUTDATED("KAZ_STA_035", "The policy was changed meanwhile; reload it and apply your change again.", ExceptionCategory.STA),
    // Evidence must cite a backup that finished successfully; a run in progress or failed proves no backup.
    STA_BACKUP_RUN_NOT_COMPLETED("KAZ_STA_036", "Only a completed backup run can be cited as evidence.", ExceptionCategory.STA),
    // A write of a runbook names the version it read; another stored version means someone changed it since.
    STA_RUNBOOK_VERSION_OUTDATED("KAZ_STA_037", "The runbook was changed meanwhile; reload it and apply your change again.", ExceptionCategory.STA),
    // Deleting the asset would leave its backup sources without the Azure resource they are read by.
    STA_COMPLIANCE_ASSET_HAS_BACKUP_SOURCES("KAZ_STA_038", "Backup sources are read through this asset. Remove them first, or retire the asset instead.", ExceptionCategory.STA),
    // Stored as a vault's last error, never thrown: a storage account the vault backs up has no asset, so no source was added for it.
    STA_BACKUP_VAULT_RESOURCES_NOT_IN_INVENTORY("KAZ_STA_039", "The vault backs up storage accounts that are not in the asset inventory. Run asset discovery, then follow the vault again.", ExceptionCategory.STA),
    // Deleting a runbook would leave the open drill tickets that rehearse it, the vulnerabilities it answers and the playbooks that combine it without their guide.
    STA_RUNBOOK_IN_USE("KAZ_STA_040", "Open drill tickets, vulnerabilities or playbooks use this runbook. Point them at another runbook first.", ExceptionCategory.STA),
    // A write of a playbook names the version it read; another stored version means someone changed it since.
    STA_PLAYBOOK_VERSION_OUTDATED("KAZ_STA_041", "The playbook was changed meanwhile; reload it and apply your change again.", ExceptionCategory.STA),
    // Deleting a playbook would leave the open incident and drill tickets worked by it without their guide, and
    // the alert routes that name it would attach a deleted playbook to every new incident.
    STA_PLAYBOOK_IN_USE("KAZ_STA_042", "Open incident or drill tickets or alert routes use this playbook. Point them at another playbook first.", ExceptionCategory.STA),
    // A full update of a ticket names the version it read; another stored version means someone changed it since.
    STA_TICKET_VERSION_OUTDATED("KAZ_STA_043", "The ticket was changed meanwhile; reload it and apply your change again.", ExceptionCategory.STA),
    // Device posture evidence records what Kazan saw when it checked a Mac; an edit could make it certify a check that never happened.
    STA_COMPLIANCE_EVIDENCE_RECORDED_BY_KAZAN("KAZ_STA_044", "Operate recorded this evidence from a device check, so it cannot be edited.", ExceptionCategory.STA),
    // Deleting a space would hide its channels from everyone but owners and admins.
    STA_CHAT_SPACE_NOT_EMPTY("KAZ_STA_045", "Space not empty: move or delete its channels first.", ExceptionCategory.STA),
    // An order built from an old list would drop or misplace what another admin added or removed meanwhile.
    STA_CHAT_SPACE_LAYOUT_STALE("KAZ_STA_048", "The order changed meanwhile; reload it and arrange it again.", ExceptionCategory.STA),
    // A full update of a space names the version it read; another stored version means another admin changed it since.
    STA_CHAT_SPACE_VERSION_OUTDATED("KAZ_STA_049", "The space was changed meanwhile; reload it and apply your change again.", ExceptionCategory.STA),
    // An update of a channel names the version it read; another stored version means another admin changed it since.
    STA_CHAT_CHANNEL_VERSION_OUTDATED("KAZ_STA_050", "The channel was changed meanwhile; reload it and apply your change again.", ExceptionCategory.STA),
    // A rename of a space section names the version it read; another stored version means another admin renamed it since.
    STA_CHAT_SPACE_GROUP_VERSION_OUTDATED("KAZ_STA_051", "The section was changed meanwhile; reload it and apply your change again.", ExceptionCategory.STA),

    // ── Upstream (KAZ_UPS) ───────────────────────────────────────────────────
    UPS_AI_UNAVAILABLE("KAZ_UPS_001", "AI service is currently unavailable.", ExceptionCategory.UPS),
    UPS_AI_ANALYSIS_FAILED("KAZ_UPS_002", "AI ticket analysis failed.", ExceptionCategory.UPS),
    // Voice needs the LiveKit media server; while it is not configured nobody can join, and the client says so.
    UPS_VOICE_UNAVAILABLE("KAZ_UPS_003", "Voice is not available right now.", ExceptionCategory.UPS);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainKazanError(String code, String message, ExceptionCategory category) {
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
