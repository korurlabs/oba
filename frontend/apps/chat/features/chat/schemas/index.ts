import { z } from "zod";
import { attachmentResponseSchema } from "@oba/shared/features/attachments/schemas";
import { organizationRoleSchema } from "@oba/shared/features/users/schema";
import { parseMentions, type ParsedMentions } from "@oba/shared/lib/mention-tokens";
import { chatVoiceStateSignalSchema } from "@/features/voice/schemas";

// ── Limits (mirror the chat requests and validator on the server) ───

export const CHAT_MESSAGE_MAX_LENGTH = 2000;
/** The composer shows its character counter from this length on. */
export const CHAT_MESSAGE_COUNTER_FROM = 1800;
export const CHAT_MAX_USER_MENTIONS = 20;
/** Distinct items of any type one message may reference, tickets among them. */
export const CHAT_MAX_TICKET_REFS = 10;
export const CHAT_MAX_FILES = 10;
/** The server's multipart limit for one send, files and message part together. */
export const CHAT_MAX_REQUEST_BYTES = 12 * 1024 * 1024;
export const CHAT_CLIENT_NONCE_MAX = 64;
export const CHAT_THREAD_TITLE_MIN = 1;
export const CHAT_THREAD_TITLE_MAX = 100;
/** The auto-archive windows a thread accepts, in minutes: 1 hour, 24 hours, 3 days, 1 week. */
export const CHAT_AUTO_ARCHIVE_OPTIONS = [60, 1440, 4320, 10080] as const;
export const CHAT_DEFAULT_AUTO_ARCHIVE_MINUTES = 10080;
export const CHAT_EMOJI_MAX = 64;
export const CHAT_MAX_REACTIONS_PER_MESSAGE = 20;
export const CHAT_SEARCH_MIN = 2;
export const CHAT_SEARCH_MAX = 100;
export const CHAT_SEARCH_PAGE_SIZE = 25;
/** Messages per page; also the most the server returns for any chat list. */
export const CHAT_PAGE_SIZE = 50;
export const CHAT_MAX_PINS = 50;
/** Unread counts are capped at this value by the server; the badge shows "99+". */
export const CHAT_UNREAD_CAP = 100;
/** The server accepts one typing signal per session in this interval and drops faster ones. */
export const CHAT_TYPING_INTERVAL_MS = 3000;
/** A typing indicator ends this long after the member's last signal. */
export const CHAT_TYPING_TIMEOUT_MS = 8000;
/** Consecutive messages of one author within this window share one header. */
export const CHAT_GROUP_WINDOW_MS = 7 * 60 * 1000;
export const CHAT_CHANNEL_NAME_MIN = 1;
export const CHAT_CHANNEL_NAME_MAX = 80;
/** The most member IDs one channel request accepts. */
export const CHAT_CHANNEL_MAX_MEMBER_IDS = 200;
export const CHAT_CHANNEL_TOPIC_MAX = 250;
/** Space and space group names. */
export const CHAT_SPACE_NAME_MAX = 80;
/** The most organization group IDs one space request accepts. */
export const CHAT_SPACE_MAX_GROUP_IDS = 200;
/** The organization groups one space can have. */
export const CHAT_SPACE_MAX_GROUPS = 50;

// ── Error codes the client reacts to ────────────────────────────────

export const CHAT_ERROR_CODES = {
  /** Send rate exceeded (429). */
  rateLimited: "GEN_API_004",
  /** Text, mention, reference or file limits (422). */
  messageInvalid: "KAZ_VAL_043",
  /** A mentioned user cannot read the conversation: no active member, or not on a private channel's list (422). */
  mentionNotMember: "KAZ_VAL_044",
  /**
   * A person a direct message or group chat is opened with or extended by,
   * who cannot open Chat in the organization (422).
   */
  memberWithoutChatAccess: "APP_VAL_002",
  /** A daily update entry sent to a channel that is not the daily updates channel (422). */
  dailyUpdateWrongChannel: "KAZ_VAL_054",
  /** A daily update entry for another user's update (403). */
  dailyUpdateNotAuthor: "KAZ_SEC_008",
  /** The daily update already has its entry in the chat (409). */
  dailyUpdateAlreadyPosted: "KAZ_STA_015",
  /**
   * A purpose other than GENERAL asked for while another live channel of the
   * organization holds it (409); `errorValues.purpose` names the purpose.
   */
  channelPurposeTaken: "KAZ_STA_016",
  /** A space layout that misses a channel or group of the space, or names one that left it (409). */
  spaceLayoutIncomplete: "KAZ_STA_048",
  /** The space was renamed or moved since the version the request names (409). */
  spaceOutdated: "KAZ_STA_049",
  /** The channel was changed since the version the request names (409). */
  channelOutdated: "KAZ_STA_050",
  /** The space group was renamed or moved since the version the request names (409). */
  spaceGroupOutdated: "KAZ_STA_051",
  /** Channel absent, deleted, of another organization, or private without the reader on its list (404). */
  channelNotFound: "KAZ_NOT_015",
  /** A reply targets another conversation (422). */
  replyOutsideConversation: "KAZ_VAL_045",
  /** Not one emoji, or 20 distinct emoji reached (422). */
  reactionInvalid: "KAZ_VAL_046",
  /** A daily update entry is edited and deleted only through the daily update (422). */
  dailyUpdateReadOnly: "KAZ_VAL_047",
  /** 50 pins reached (422). */
  pinLimitReached: "KAZ_VAL_048",
  /** The message already has a thread (409); `errorValues.threadId` names it. */
  threadExists: "KAZ_STA_013",
  /** A delete by a reader who is neither the author nor an organization OWNER or ADMIN (403). */
  deleteRefused: "KAZ_SEC_007",
  /** Message absent, deleted or of another organization (404). */
  messageNotFound: "KAZ_NOT_013",
  /** Thread absent or of another organization (404). */
  threadNotFound: "KAZ_NOT_014",
  /**
   * The thread is closed (409): a send or an edit in it, or an archive of it,
   * is refused until it is reopened.
   */
  threadClosed: "KAZ_STA_014",
  /** A voice token asked for a channel that is not a voice channel (422). */
  voiceChannelNotVoice: "KAZ_VAL_114",
  /** Voice calls are not set up on the server (503). */
  voiceUnavailable: "KAZ_UPS_003",
} as const;

/**
 * The refusals of a channel write that the channel dialogs explain in the
 * reader's language next to the form; the channel mutations do not toast
 * them again. `ORG_SEC_003` is the organization-level refusal of a reader who
 * is no longer OWNER or ADMIN. `chat-channel-dialog.tsx` maps each of these
 * codes to its text, keyed by `ChatChannelDialogErrorCode`, so a code added
 * here without a text does not compile.
 */
const CHAT_CHANNEL_DIALOG_ERROR_CODE_LIST = [
  CHAT_ERROR_CODES.channelPurposeTaken,
  CHAT_ERROR_CODES.channelNotFound,
  "ORG_SEC_003",
] as const;

export type ChatChannelDialogErrorCode = (typeof CHAT_CHANNEL_DIALOG_ERROR_CODE_LIST)[number];

export const CHAT_CHANNEL_DIALOG_ERROR_CODES: ReadonlySet<string> = new Set<string>(
  CHAT_CHANNEL_DIALOG_ERROR_CODE_LIST,
);

/** True when the code is one of `CHAT_CHANNEL_DIALOG_ERROR_CODES`. */
export function isChatChannelDialogErrorCode(code: string): code is ChatChannelDialogErrorCode {
  return CHAT_CHANNEL_DIALOG_ERROR_CODES.has(code);
}

// ── Tokens ──────────────────────────────────────────────────────────
// `parseChatTokens` reads tokens with the grammar in
// `@oba/shared/lib/mention-tokens`: nothing inside an inline code span or a
// fenced block is a token, so it is neither a mention nor counted against the
// limits.

const UUID_PATTERN = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
export const CHAT_MENTION_EVERYONE = "everyone";
export const CHAT_MENTION_HERE = "here";
/** Group 1 is `everyone`, `here` or a user ID. */
export const CHAT_USER_TOKEN_PATTERN = new RegExp(`<@(everyone|here|${UUID_PATTERN})>`, "g");
/** Group 1 is a ticket ID. */
export const CHAT_TICKET_TOKEN_PATTERN = new RegExp(`<#(${UUID_PATTERN})>`, "g");

export const chatUserToken = (userId: string) => `<@${userId}>`;
export const chatTicketToken = (ticketId: string) => `<#${ticketId}>`;

export interface ChatTokens extends ParsedMentions {
  /**
   * The tickets among `entities`, in text order over both token forms. The
   * server numbers the ticket snapshots of a message the same way, and a
   * snapshot whose ticket was removed is found by that position.
   */
  ticketIds: string[];
}

/** Reads the tokens outside code; a repeated target counts once, as on the server. */
export function parseChatTokens(content: string): ChatTokens {
  const mentions = parseMentions(content);
  const ticketIds = mentions.entities.filter(({ type }) => type === "TICKET").map(({ id }) => id);
  return { ...mentions, ticketIds };
}

// ── Enum Schemas ────────────────────────────────────────────────────

/**
 * How a channel works; set at creation and never changed. `TEXT` holds messages;
 * `VOICE` is a call room and holds no messages.
 */
export const ChatChannelTypeSchema = z.enum(["TEXT", "VOICE"]);
export type ChatChannelType = z.infer<typeof ChatChannelTypeSchema>;
export const ChatChannelType = ChatChannelTypeSchema.enum;

/**
 * What a channel is for. `DAILY_UPDATES` is the one channel of the
 * organization that receives the daily update entries; `PULL_REQUESTS` is the
 * one channel for the team's pull request talk. Each purpose other than
 * `GENERAL` has at most one live channel per organization, always public.
 */
export const ChatChannelPurposeSchema = z.enum(["GENERAL", "DAILY_UPDATES", "PULL_REQUESTS"]);
export type ChatChannelPurpose = z.infer<typeof ChatChannelPurposeSchema>;
export const ChatChannelPurpose = ChatChannelPurposeSchema.enum;

/**
 * `PUBLIC`: every member of the organization reads it; `PRIVATE`: only the users on its member list;
 * `DIRECT`: a direct message or group chat, read by its members only.
 */
export const ChatChannelVisibilitySchema = z.enum(["PUBLIC", "PRIVATE", "DIRECT"]);
export type ChatChannelVisibility = z.infer<typeof ChatChannelVisibilitySchema>;
export const ChatChannelVisibility = ChatChannelVisibilitySchema.enum;

/** ONE_TO_ONE: a direct message between two people. GROUP: a group chat its owner manages. */
export const ChatDirectKindSchema = z.enum(["ONE_TO_ONE", "GROUP"]);
export type ChatDirectKind = z.infer<typeof ChatDirectKindSchema>;
export const ChatDirectKind = ChatDirectKindSchema.enum;

/** What a system message of a group chat records; the server writes it, nobody changes it. */
export const ChatSystemEventSchema = z.enum([
  "GROUP_CREATED",
  "MEMBERS_ADDED",
  "MEMBER_REMOVED",
  "MEMBER_LEFT",
  "GROUP_RENAMED",
  "OWNER_CHANGED",
]);
export type ChatSystemEvent = z.infer<typeof ChatSystemEventSchema>;
export const ChatSystemEvent = ChatSystemEventSchema.enum;

/** Most people in a group chat, its owner included. */
export const CHAT_GROUP_MAX_MEMBERS = 32;
/** Fewest other people a group starts with; one other person is a direct message. */
export const CHAT_GROUP_MIN_OTHERS = 2;
export const CHAT_GROUP_NAME_MAX = 80;
/** Most conversations one forward reaches. */
export const CHAT_FORWARD_MAX_TARGETS = 5;

/**
 * The effective status of a thread. `ARCHIVED` covers an archive by hand and
 * one by inactivity; `CLOSED` is read-only and never archives by itself.
 */
export const ChatThreadStatusSchema = z.enum(["ACTIVE", "CLOSED", "ARCHIVED"]);
export type ChatThreadStatus = z.infer<typeof ChatThreadStatusSchema>;
export const ChatThreadStatus = ChatThreadStatusSchema.enum;

export const ChatAutoArchiveMinutesSchema = z.literal(CHAT_AUTO_ARCHIVE_OPTIONS);
export type ChatAutoArchiveMinutes = (typeof CHAT_AUTO_ARCHIVE_OPTIONS)[number];

// ── Request Schemas ─────────────────────────────────────────────────

/**
 * Keyset cursor of a message list: at most one of the three is set (the
 * server answers 422 `KAZ_VAL_049` otherwise); none asks for the newest page.
 */
export const chatMessageCursorSchema = z.object({
  before: z.string().optional(),
  after: z.string().optional(),
  around: z.string().optional(),
});

/** A thread page; the thread fixes the channel. */
export const chatMessageQueryParamsSchema = chatMessageCursorSchema.extend({
  limit: z.number().int().min(1).max(CHAT_PAGE_SIZE).optional(),
});

/**
 * A channel page. `day` (YYYY-MM-DD, a day in Europe/Istanbul) and
 * `authorId` narrow every page direction, so `hasOlder` and `hasNewer`
 * describe the filtered rows.
 */
export const chatChannelMessageQueryParamsSchema = chatMessageQueryParamsSchema.extend({
  channelId: z.string(),
  day: z.string().optional(),
  authorId: z.string().optional(),
});

/**
 * The JSON part `message` of a send; files travel as separate `files` parts.
 * A `threadId` of another channel is 404 `KAZ_NOT_014`. `dailyUpdateId`
 * posts the entry of the reader's own daily update (empty `content` is then
 * accepted) and only in the daily updates channel.
 */
export const chatMessageCreateRequestSchema = z.object({
  channelId: z.string(),
  content: z.string().max(CHAT_MESSAGE_MAX_LENGTH).nullable().optional(),
  threadId: z.string().nullable().optional(),
  dailyUpdateId: z.string().nullable().optional(),
  replyToMessageId: z.string().nullable().optional(),
  clientNonce: z.string().min(1).max(CHAT_CLIENT_NONCE_MAX),
});

/** A group chat: an optional name and the other people in it (the creator joins on its own). */
export const chatGroupCreateRequestSchema = z.object({
  name: z.string().max(CHAT_GROUP_NAME_MAX).nullable(),
  userIds: z
    .array(z.string())
    .min(CHAT_GROUP_MIN_OTHERS)
    .max(CHAT_GROUP_MAX_MEMBERS - 1),
});

/** The conversations a message is forwarded to. */
export const chatMessageForwardRequestSchema = z.object({
  channelIds: z.array(z.string()).min(1).max(CHAT_FORWARD_MAX_TARGETS),
});

export const chatMessageUpdateRequestSchema = z.object({
  content: z.string().max(CHAT_MESSAGE_MAX_LENGTH),
});

export const chatReactionRequestSchema = z.object({
  emoji: z.string().min(1).max(CHAT_EMOJI_MAX),
});

/** `threadId` null marks the channel itself. The server only moves the position forward. */
export const chatReadStateRequestSchema = z.object({
  channelId: z.string(),
  threadId: z.string().nullable(),
  lastReadMessageId: z.string(),
});

/** Without `channelId` the search covers every channel the reader can read. */
export const chatSearchParamsSchema = z.object({
  q: z.string().min(CHAT_SEARCH_MIN).max(CHAT_SEARCH_MAX),
  channelId: z.string().optional(),
  /** Search the reader's direct messages and group chats instead of the channels. */
  direct: z.boolean().optional(),
  authorId: z.string().optional(),
  before: z.string().optional(),
  limit: z.number().int().min(1).max(CHAT_PAGE_SIZE).optional(),
});

export const chatPinsParamsSchema = z.object({
  channelId: z.string(),
  before: z.string().optional(),
  limit: z.number().int().min(1).max(CHAT_PAGE_SIZE).optional(),
});

export const chatThreadListParamsSchema = z.object({
  channelId: z.string(),
  status: ChatThreadStatusSchema,
  before: z.string().optional(),
  limit: z.number().int().min(1).max(CHAT_PAGE_SIZE).optional(),
});

/** `title` null takes the server's default derived from the root message. */
export const chatThreadCreateRequestSchema = z.object({
  rootMessageId: z.string(),
  title: z.string().trim().min(CHAT_THREAD_TITLE_MIN).max(CHAT_THREAD_TITLE_MAX).nullable().optional(),
});

export const chatThreadUpdateRequestSchema = z.object({
  title: z.string().trim().min(CHAT_THREAD_TITLE_MIN).max(CHAT_THREAD_TITLE_MAX),
  autoArchiveMinutes: ChatAutoArchiveMinutesSchema,
});

export const chatThreadStatusUpdateRequestSchema = z.object({
  status: ChatThreadStatusSchema,
});

/**
 * Without `channelId` the organization's active members. With it, the
 * channel's readers. `includeAgents` adds the agents, for the `@` list only,
 * so a person can address an agent in its thread.
 */
export const chatMembersParamsSchema = z.object({
  search: z.string().optional(),
  channelId: z.string().optional(),
  /** The readers of a space, when no `channelId` is given. */
  spaceId: z.string().optional(),
  includeAgents: z.boolean().optional(),
});

/**
 * OWNER and ADMIN only. Every channel is public: its readers are its space's.
 * `type` left out means `TEXT`; a `VOICE` channel takes only the GENERAL
 * purpose (422 `KAZ_VAL_112`).
 */
export const chatChannelCreateRequestSchema = z.object({
  name: z.string().trim().min(CHAT_CHANNEL_NAME_MIN).max(CHAT_CHANNEL_NAME_MAX),
  type: ChatChannelTypeSchema.optional(),
  purpose: ChatChannelPurposeSchema,
  /** A GENERAL channel's space; null puts it into the organization's first space. */
  spaceId: z.string().nullable().optional(),
  /** Null lists it at the top of its space. */
  spaceGroupId: z.string().nullable().optional(),
  topic: z.string().trim().min(1).max(CHAT_CHANNEL_TOPIC_MAX).nullable().optional(),
});

/**
 * A full update; the type cannot change. Another `spaceId` moves the channel
 * there; null `spaceGroupId` takes it out of its group, and null `topic`
 * clears it. `version` is the one the reader saw: with an outdated one the
 * server changes nothing (409 `KAZ_STA_050`), and without one it would keep
 * the stored place and topic, so it is always sent. `DAILY_UPDATES` moves the
 * purpose here, and the previous holder becomes `GENERAL`.
 */
export const chatChannelUpdateRequestSchema = chatChannelCreateRequestSchema
  .omit({ type: true })
  .required({ spaceId: true, spaceGroupId: true, topic: true })
  .extend({ version: z.number() });

const chatSpaceNameSchema = z.string().trim().min(1).max(CHAT_SPACE_NAME_MAX);

/** OWNER and ADMIN only. The creator is named on the space with `memberIds`. */
export const chatSpaceCreateRequestSchema = z.object({
  name: chatSpaceNameSchema,
  memberIds: z.array(z.string()).max(CHAT_CHANNEL_MAX_MEMBER_IDS),
  groupIds: z.array(z.string()).max(CHAT_SPACE_MAX_GROUP_IDS),
});

/** Names a new space group. */
export const chatSpaceNameRequestSchema = z.object({ name: chatSpaceNameSchema });

/** Renames a space or a space group. `version` is the one the reader saw, so a name that someone else gave meanwhile is not overwritten. */
export const chatSpaceUpdateRequestSchema = chatSpaceNameRequestSchema.extend({ version: z.number() });

/** Assigns organization groups to a space; assigned ones stay. */
export const chatSpaceOrganizationGroupsRequestSchema = z.object({
  groupIds: z.array(z.string()).min(1).max(CHAT_SPACE_MAX_GROUP_IDS),
});

/** The channel dialog. An empty topic means none. */
export const chatChannelFormSchema = z.object({
  name: z
    .string()
    .trim()
    .min(CHAT_CHANNEL_NAME_MIN, "chat.channels.dialog.nameRequired")
    .max(CHAT_CHANNEL_NAME_MAX, "chat.channels.dialog.nameTooLong"),
  type: ChatChannelTypeSchema,
  spaceId: z.string().min(1, "chat.channels.dialog.spaceRequired"),
  spaceGroupId: z.string().min(1),
  topic: z.string().trim().max(CHAT_CHANNEL_TOPIC_MAX, "chat.channels.dialog.topicTooLong"),
});

const chatSpaceFormNameSchema = z
  .string()
  .trim()
  .min(1, "chat.spaces.dialog.nameRequired")
  .max(CHAT_SPACE_NAME_MAX, "chat.spaces.dialog.nameTooLong");

/**
 * The space dialog: the people to add and every organization group the
 * space should have once saved (the assigned ones included).
 */
export const chatSpaceFormSchema = z.object({
  name: chatSpaceFormNameSchema,
  memberIds: z.array(z.string()).max(CHAT_CHANNEL_MAX_MEMBER_IDS, "chat.spaces.dialog.tooManyMembers"),
  groupIds: z.array(z.string()).max(CHAT_SPACE_MAX_GROUPS, "chat.spaces.dialog.tooManyGroups"),
});

/** The space group dialog. */
export const chatSpaceGroupFormSchema = z.object({ name: chatSpaceFormNameSchema });

const chatSpaceLayoutChannelSchema = z.object({ channelId: z.string(), version: z.number() });

/** Every live ungrouped channel, group and grouped channel of a space once, in order, each with the version the reader saw. */
export const chatSpaceLayoutRequestSchema = z.object({
  channels: z.array(chatSpaceLayoutChannelSchema),
  groups: z.array(
    z.object({ spaceGroupId: z.string(), version: z.number(), channels: z.array(chatSpaceLayoutChannelSchema) }),
  ),
});

/** Adds users to a space or a group chat. */
export const chatChannelMembersRequestSchema = z.object({
  userIds: z.array(z.string()).min(1).max(CHAT_CHANNEL_MAX_MEMBER_IDS),
});

/** Body of the typing frame; `threadId` null is the channel itself. */
export const chatTypingRequestSchema = z.object({
  channelId: z.string(),
  threadId: z.string().nullable(),
});

// ── Form Schemas ────────────────────────────────────────────────────
// The messages are i18n keys of the `chat` namespace. The limits mirror the
// server, which answers 422 `KAZ_VAL_043` for the same cases.

/** A browser `File`; checked without referencing `File` at import time, so the module loads on the server. */
const fileSchema = z.custom<File>((value) => typeof File !== "undefined" && value instanceof File);

/**
 * The composer's content (markdown with tokens, as sent) and files. Text or
 * at least one file is required; length counts raw characters, tokens
 * included; mentions and references count once each and never inside code.
 */
export const chatComposerSchema = z
  .object({
    content: z.string(),
    files: z.array(fileSchema),
  })
  .superRefine((value, ctx) => {
    if (value.content.trim().length === 0 && value.files.length === 0) {
      ctx.addIssue({ code: "custom", path: ["content"], message: "chat.composer.empty" });
    }
    if (value.content.length > CHAT_MESSAGE_MAX_LENGTH) {
      ctx.addIssue({ code: "custom", path: ["content"], message: "chat.composer.tooLong" });
    }
    const tokens = parseChatTokens(value.content);
    if (tokens.userIds.length > CHAT_MAX_USER_MENTIONS) {
      ctx.addIssue({ code: "custom", path: ["content"], message: "chat.composer.tooManyMentions" });
    }
    if (tokens.entities.length > CHAT_MAX_TICKET_REFS) {
      ctx.addIssue({ code: "custom", path: ["content"], message: "chat.composer.tooManyTicketRefs" });
    }
    if (value.files.length > CHAT_MAX_FILES) {
      ctx.addIssue({ code: "custom", path: ["files"], message: "chat.composer.tooManyFiles" });
    }
    const totalBytes = value.files.reduce((sum, file) => sum + file.size, 0);
    if (totalBytes > CHAT_MAX_REQUEST_BYTES) {
      ctx.addIssue({ code: "custom", path: ["files"], message: "chat.composer.filesTooLarge" });
    }
  });

export const chatThreadTitleFormSchema = z.object({
  title: z
    .string()
    .trim()
    .min(CHAT_THREAD_TITLE_MIN, "chat.thread.titleRequired")
    .max(CHAT_THREAD_TITLE_MAX, "chat.thread.titleTooLong"),
  autoArchiveMinutes: ChatAutoArchiveMinutesSchema,
});

// ── Response Schemas ────────────────────────────────────────────────

/** The author of a message (`TicketCreatedByResponse` on the server). */
export const chatAuthorResponseSchema = z.object({
  userId: z.string(),
  email: z.string(),
  firstName: z.string().nullable().optional(),
  lastName: z.string().nullable().optional(),
});

/** A user referenced by a page; `member` false renders "@unknown member". */
export const chatUserResponseSchema = z.object({
  userId: z.string(),
  firstName: z.string().nullable(),
  lastName: z.string().nullable(),
  email: z.string().nullable(),
  member: z.boolean(),
});

export const chatReplyPreviewResponseSchema = z.object({
  messageId: z.string(),
  deleted: z.boolean(),
  /** Null when the quoted message was deleted. */
  authorId: z.string().nullable(),
  /** First 200 characters with tokens rendered; empty when deleted. */
  snippet: z.string(),
  /**
   * Files of the quoted message; empty when it was deleted or has none. The
   * default reads a response of a server that does not send them yet.
   */
  attachments: z.array(attachmentResponseSchema).default([]),
});

/** One `<#ticketId>` token with the snapshot taken at send time. */
export const chatTicketRefResponseSchema = z.object({
  /** Null once the ticket row was removed. */
  ticketId: z.string().nullable(),
  boardId: z.string(),
  ticketKey: z.string(),
  ticketTitle: z.string(),
  /** True when the reader is a member of the ticket's board and the ticket is live. */
  canOpen: z.boolean(),
});

/** A ticket key typed as plain text that the reader can open; keys the reader cannot open are absent. */
export const chatLinkedTicketResponseSchema = z.object({
  ticketKey: z.string(),
  ticketId: z.string(),
  boardId: z.string(),
});

export const chatReactionSummaryResponseSchema = z.object({
  emoji: z.string(),
  count: z.number(),
  reactedByMe: z.boolean(),
  /** The first 10 users who reacted, in reaction order. */
  userIds: z.array(z.string()),
});

export const chatThreadSummaryResponseSchema = z.object({
  threadId: z.string(),
  title: z.string(),
  messageCount: z.number(),
  lastMessageAt: z.string(),
  status: ChatThreadStatusSchema,
  /** Up to 3 members: the most recent repliers, then the creator. */
  memberPreviewIds: z.array(z.string()),
  memberCount: z.number(),
});

export const chatMessageResponseSchema = z.object({
  id: z.string(),
  organizationId: z.string(),
  /** A thread message carries its thread's channel. */
  channelId: z.string(),
  /** Null for a message of the channel itself. */
  threadId: z.string().nullable(),
  /** Set for a daily update entry, which is read-only in the chat; null for any other message. */
  dailyUpdateId: z.string().nullable(),
  /** Set for a pull request share entry, which is read-only in the chat; null for any other message and for placeholders. */
  pullRequestShareId: z.string().nullable(),
  /** True for the placeholder of a deleted thread root: no author, empty content, `thread` set. */
  deleted: z.boolean(),
  /** Null for the placeholder of a deleted thread root. */
  author: chatAuthorResponseSchema.nullable(),
  /** Markdown with tokens as stored; empty for a daily update or a placeholder. */
  content: z.string(),
  createdAt: z.string(),
  editedAt: z.string().nullable(),
  pinnedAt: z.string().nullable(),
  /** The sender's nonce, only in the response to the send that created the message. */
  clientNonce: z.string().nullable(),
  replyTo: chatReplyPreviewResponseSchema.nullable(),
  mentionedUserIds: z.array(z.string()),
  mentionsEveryone: z.boolean(),
  mentionsHere: z.boolean(),
  /** Computed for the reader: direct mention, `@everyone`, or `@here` while the reader was online. */
  mentionsMe: z.boolean(),
  /**
   * Computed for the reader: someone else's message quoting a live message of
   * the reader. False for the reader's own messages and when the quoted
   * message was deleted. Highlighted like a mention.
   */
  repliesToMe: z.boolean(),
  ticketRefs: z.array(chatTicketRefResponseSchema),
  linkedTickets: z.array(chatLinkedTicketResponseSchema),
  attachments: z.array(attachmentResponseSchema),
  reactions: z.array(chatReactionSummaryResponseSchema),
  /** The thread started on this message; null when there is none. */
  thread: chatThreadSummaryResponseSchema.nullable(),
  /**
   * What a system message of a group chat records; null for every message a
   * person wrote. The content of GROUP_RENAMED is the new name. Defaults keep
   * copies cached before the field existed readable.
   */
  systemEvent: ChatSystemEventSchema.nullish().transform((value) => value ?? null),
  /** The users a system message is about; each is in `users`. */
  systemUserIds: z.array(z.string()).optional().default([]),
  /** The author forwarded it from another conversation, which it does not name. */
  forwarded: z.boolean().optional().default(false),
  /** Every author, mentioned and quoted user of the message, by user ID. */
  users: z.record(z.string(), chatUserResponseSchema),
  /**
   * The row's last change (ISO instant, the server's `updatedAt`). REST
   * responses and realtime payloads carry the same value, so a copy is only
   * replaced by a newer one; compare with `compareChatVersions`. Null for the
   * deleted placeholder of a thread root, which counts as the oldest.
   */
  version: z.string().nullable(),
});

/**
 * A keyset page. `items` are oldest first for the channel and thread lists,
 * newest pin first for pins and newest first for search.
 */
export const chatMessagePageSchema = z.object({
  items: z.array(chatMessageResponseSchema),
  hasOlder: z.boolean(),
  hasNewer: z.boolean(),
});

export const chatThreadResponseSchema = z.object({
  id: z.string(),
  channelId: z.string(),
  rootMessageId: z.string(),
  /** The root message; the deleted placeholder when the root was deleted. */
  rootMessage: chatMessageResponseSchema,
  title: z.string(),
  createdBy: z.string(),
  messageCount: z.number(),
  lastMessageAt: z.string(),
  autoArchiveMinutes: z.number(),
  status: ChatThreadStatusSchema,
  /**
   * When the status last changed; null when it never did. For a thread
   * archived by inactivity it is the end of its window.
   */
  statusChangedAt: z.string().nullable(),
  /** Who changed the status last; null when it never changed and for an archive by inactivity. */
  statusChangedBy: chatUserResponseSchema.nullable(),
  /** True when the reader is a member of the thread. */
  member: z.boolean(),
  members: z.array(chatUserResponseSchema),
  /** True when the reader may rename the thread, change its auto-archive window and set its status. */
  canManage: z.boolean(),
});

/** Threads by most recent activity first. */
export const chatThreadPageSchema = z.object({
  items: z.array(chatThreadResponseSchema),
  hasMore: z.boolean(),
});

/** The reader's unread state in one channel or one thread. */
export const chatConversationUnreadResponseSchema = z.object({
  /** The channel ID or the thread ID. */
  id: z.string(),
  /** The channel itself (equal to `id`) or the thread's channel. */
  channelId: z.string(),
  /** The channel's space; null without one and for a direct conversation. */
  spaceId: z.string().nullable().optional(),
  unread: z.number(),
  /** The unread messages among `unread` that notify the reader. */
  mentionCount: z.number(),
  /** Null before the reader's first read position. */
  lastReadMessageId: z.string().nullable(),
  /** The creation time of that message; the "New messages" divider follows it. */
  lastReadAt: z.string().nullable(),
});

/**
 * The reader's unread state in every channel the reader can read and every
 * active thread the reader is a member of. Every count except `mentionTotal`
 * is capped at `CHAT_UNREAD_CAP`. A notification is an unread message of
 * someone else that mentions the reader (directly, or through `@here` while
 * the reader was online), mentions `@everyone`, or replies to a live message
 * of the reader.
 */
export const chatUnreadResponseSchema = z.object({
  channels: z.array(chatConversationUnreadResponseSchema),
  threads: z.array(chatConversationUnreadResponseSchema),
  total: z.number(),
  /** The notification counts of every channel and thread added up; it can exceed the cap. */
  mentionTotal: z.number(),
});

/**
 * One reader of a channel or a thread and how far they have read it. A
 * reader has read a message when (`lastReadAt`, `lastReadMessageId`) is at
 * or after the message's (`createdAt`, `id`), and counts for it only when
 * `memberSince` is at or before its `createdAt`.
 */
export const chatReadReceiptResponseSchema = z.object({
  userId: z.string(),
  /** For a channel the later of the organization and the channel join; for a thread its creation. */
  memberSince: z.string(),
  /** Null before the reader's first read. */
  lastReadMessageId: z.string().nullable(),
  /** The creation time of that message; null before the first read. */
  lastReadAt: z.string().nullable(),
});

/**
 * Every reader of a channel or a thread: active people (no agents) who read
 * the channel, or the thread's members who still read its channel.
 * READ_RECEIPT signals on the channel's read receipt topic keep it current.
 */
export const chatReadReceiptsResponseSchema = z.object({
  channelId: z.string(),
  /** Null for the channel itself. */
  threadId: z.string().nullable(),
  readers: z.array(chatReadReceiptResponseSchema),
});

/**
 * A channel the reader sees in the list. OWNER and ADMIN see every private
 * channel, with `member` false until they add themselves; only then do they
 * read its content.
 */
export const chatChannelResponseSchema = z.object({
  id: z.string(),
  /** Sent back with a change, which the server refuses once the channel has a newer one. */
  version: z.number(),
  name: z.string(),
  /** URL segment of the channel, unique among the organization's live channels. */
  slug: z.string(),
  type: ChatChannelTypeSchema,
  purpose: ChatChannelPurposeSchema,
  visibility: ChatChannelVisibilitySchema,
  /** True when the reader is on a private channel's list; true for every reader of a public channel. */
  member: z.boolean(),
  /** The member list's size for a private channel; the organization's active members for a public one. */
  memberCount: z.number(),
  /** Null for a channel with a purpose other than GENERAL, which belongs to no space. */
  spaceId: z.string().nullable(),
  /** Null for a channel at the top of its space. */
  spaceGroupId: z.string().nullable(),
  /** Place in its group, or among the ungrouped channels of its space. */
  position: z.number(),
  topic: z.string().nullable(),
  createdAt: z.string(),
});

/**
 * A chat space (a Discord server). OWNER and ADMIN get every space, with
 * `member` false where they do not read it; `organizationGroups` and
 * `memberIds` (the people named on the space, not those a group reaches) are
 * filled for them only.
 */
export const chatSpaceResponseSchema = z.object({
  id: z.string(),
  /** Sent back with a rename, which the server refuses once the space has a newer one. */
  version: z.number(),
  name: z.string(),
  position: z.number(),
  member: z.boolean(),
  memberCount: z.number(),
  groups: z.array(z.object({ id: z.string(), version: z.number(), name: z.string(), position: z.number() })),
  organizationGroups: z.array(z.object({ id: z.string(), name: z.string(), type: z.string() })),
  memberIds: z.array(z.string()),
  /** The people of `memberIds` by id; `member` false for someone who left the organization. */
  users: z.record(z.string(), chatUserResponseSchema),
  createdAt: z.string(),
});

/** A saved layout: the space with its groups, and every channel's new version. */
export const chatSpaceLayoutResponseSchema = z.object({
  space: chatSpaceResponseSchema,
  channels: z.array(z.object({ id: z.string(), version: z.number() })),
});

/**
 * A direct message or group chat the reader is in. It is a channel: its
 * messages, unread count and realtime topic are those of the channel `id`.
 */
export const chatDirectConversationResponseSchema = z.object({
  id: z.string(),
  kind: ChatDirectKindSchema,
  /** A group's name; null for a direct message and for a group without one. */
  name: z.string().nullable(),
  /** A group's owner, who alone adds, removes, renames and deletes; null for a direct message. */
  ownerId: z.string().nullable(),
  /** Longest-standing first, the reader included. */
  memberIds: z.array(z.string()),
  /** The members and the users the last message names. */
  users: z.record(z.string(), chatUserResponseSchema),
  lastMessage: chatMessageResponseSchema.nullable(),
  lastActivityAt: z.string(),
  createdAt: z.string(),
});

/** An active member; the server lists online members first, then by name. */
export const chatMemberResponseSchema = z.object({
  userId: z.string(),
  firstName: z.string().nullable(),
  lastName: z.string().nullable(),
  email: z.string().nullable(),
  role: organizationRoleSchema,
  online: z.boolean(),
  /** True when the member can open Kazan in the organization; a missing flag means no access. */
  kazanAccess: z.boolean().optional(),
  /** True when the member holds the Chat app, so a channel or direct conversation may include them; a missing flag means no access. */
  chatAccess: z.boolean().optional(),
});

// ── Realtime Signal Schemas ─────────────────────────────────────────
// Signals carry IDs and Oba user IDs, never reader-specific data. Only
// MESSAGE_CREATED and MESSAGE_UPDATED may carry the message itself, built for
// no particular reader; the client fills in the reader's own fields.

export const chatMessageSignalSchema = z.object({
  type: z.enum(["MESSAGE_CREATED", "MESSAGE_UPDATED", "MESSAGE_DELETED"]),
  messageId: z.string(),
  threadId: z.string().nullable(),
  authorId: z.string().nullable(),
  createdAt: z.string().nullable(),
  /** The sender's nonce on a `MESSAGE_CREATED` from a user send; null otherwise. */
  clientNonce: z.string().nullable(),
  /** The message's `version` after the change; null on MESSAGE_DELETED. */
  version: z.string().nullable(),
  /**
   * The message as no particular reader sees it: `mentionsMe`, `repliesToMe`
   * and every `reactedByMe` false, no `linkedTickets`, no `dailyUpdate`.
   * Null on MESSAGE_DELETED, and whenever the reader's copy depends on facts
   * only the server knows (ticket references, `@here`, daily update entries)
   * or the server could not build it: the client fetches the message then.
   */
  message: chatMessageResponseSchema.nullable(),
});

export const chatThreadSignalSchema = z.object({
  type: z.enum(["THREAD_CREATED", "THREAD_UPDATED"]),
  threadId: z.string(),
  rootMessageId: z.string(),
});

export const chatReactionSignalSchema = z.object({
  type: z.literal("REACTION_CHANGED"),
  messageId: z.string(),
  threadId: z.string().nullable(),
  emoji: z.string(),
  userId: z.string(),
  added: z.boolean(),
});

export const chatPinSignalSchema = z.object({
  type: z.literal("PIN_CHANGED"),
  messageId: z.string(),
  threadId: z.string().nullable(),
  pinned: z.boolean(),
});

export const chatTypingSignalSchema = z.object({
  type: z.literal("TYPING"),
  userId: z.string(),
  /** Null for the channel. */
  threadId: z.string().nullable(),
});

export const chatPresenceSignalSchema = z.object({
  type: z.literal("PRESENCE"),
  userId: z.string(),
  online: z.boolean(),
});

/**
 * A channel was created, changed, moved or deleted. A channel without a
 * space signals on the organization topic, a space channel on the own queue
 * of its space's readers.
 */
export const chatChannelSignalSchema = z.object({
  type: z.literal("CHANNEL_CHANGED"),
  channelId: z.string(),
});

/** A frame of the organization topic or of a channel topic. */
export const chatSignalSchema = z.discriminatedUnion("type", [
  chatMessageSignalSchema,
  chatThreadSignalSchema,
  chatReactionSignalSchema,
  chatPinSignalSchema,
  chatTypingSignalSchema,
  chatPresenceSignalSchema,
  chatChannelSignalSchema,
  chatVoiceStateSignalSchema,
]);

export const chatUnreadSignalSchema = z.object({
  type: z.literal("UNREAD_CHANGED"),
  unread: chatUnreadResponseSchema,
});

export const chatThreadMembershipSignalSchema = z.object({
  type: z.literal("THREAD_MEMBERSHIP_CHANGED"),
  threadId: z.string(),
  member: z.boolean(),
});

/**
 * A reader's position moved forward in the channel or one of its threads. It
 * arrives on the channel's read receipt topic only, never on the channel
 * topic, so clients built before it never see it.
 */
export const chatReadReceiptSignalSchema = z.object({
  type: z.literal("READ_RECEIPT"),
  channelId: z.string(),
  /** Null for the channel itself. */
  threadId: z.string().nullable(),
  userId: z.string(),
  lastReadMessageId: z.string(),
  lastReadAt: z.string(),
});

/**
 * A space, its groups, its readers or its layout changed, or the order of
 * the spaces. It reaches the space's readers, the users it concerns and the
 * online OWNER and ADMIN, on their own queues.
 */
export const chatSpaceSignalSchema = z.object({
  type: z.literal("SPACE_CHANGED"),
  spaceId: z.string(),
});

/** A frame of the reader's own queue. */
export const chatUserSignalSchema = z.discriminatedUnion("type", [
  chatUnreadSignalSchema,
  chatThreadMembershipSignalSchema,
  chatChannelSignalSchema,
  chatSpaceSignalSchema,
  chatVoiceStateSignalSchema,
]);

// ── Inferred Types ──────────────────────────────────────────────────

export type ChatMessageCursor = z.infer<typeof chatMessageCursorSchema>;
export type ChatMessageQueryParams = z.infer<typeof chatMessageQueryParamsSchema>;
export type ChatChannelMessageQueryParams = z.infer<typeof chatChannelMessageQueryParamsSchema>;
export type ChatMessageCreateRequest = z.infer<typeof chatMessageCreateRequestSchema>;
export type ChatMessageUpdateRequest = z.infer<typeof chatMessageUpdateRequestSchema>;
export type ChatReactionRequest = z.infer<typeof chatReactionRequestSchema>;
export type ChatReadStateRequest = z.infer<typeof chatReadStateRequestSchema>;
export type ChatSearchParams = z.infer<typeof chatSearchParamsSchema>;
export type ChatPinsParams = z.infer<typeof chatPinsParamsSchema>;
export type ChatThreadListParams = z.infer<typeof chatThreadListParamsSchema>;
export type ChatMembersParams = z.infer<typeof chatMembersParamsSchema>;
export type ChatChannelCreateRequest = z.infer<typeof chatChannelCreateRequestSchema>;
export type ChatChannelUpdateRequest = z.infer<typeof chatChannelUpdateRequestSchema>;
export type ChatChannelMembersRequest = z.infer<typeof chatChannelMembersRequestSchema>;
export type ChatThreadCreateRequest = z.infer<typeof chatThreadCreateRequestSchema>;
export type ChatThreadUpdateRequest = z.infer<typeof chatThreadUpdateRequestSchema>;
export type ChatThreadStatusUpdateRequest = z.infer<typeof chatThreadStatusUpdateRequestSchema>;
export type ChatTypingRequest = z.infer<typeof chatTypingRequestSchema>;
export type ChatComposerValues = z.infer<typeof chatComposerSchema>;
export type ChatThreadTitleFormValues = z.infer<typeof chatThreadTitleFormSchema>;
export type ChatAuthorResponse = z.infer<typeof chatAuthorResponseSchema>;
export type ChatUserResponse = z.infer<typeof chatUserResponseSchema>;
export type ChatReplyPreviewResponse = z.infer<typeof chatReplyPreviewResponseSchema>;
export type ChatTicketRefResponse = z.infer<typeof chatTicketRefResponseSchema>;
export type ChatLinkedTicketResponse = z.infer<typeof chatLinkedTicketResponseSchema>;
export type ChatReactionSummaryResponse = z.infer<typeof chatReactionSummaryResponseSchema>;
export type ChatThreadSummaryResponse = z.infer<typeof chatThreadSummaryResponseSchema>;
export type ChatMessageResponse = z.infer<typeof chatMessageResponseSchema>;
export type ChatMessagePage = z.infer<typeof chatMessagePageSchema>;
export type ChatThreadResponse = z.infer<typeof chatThreadResponseSchema>;
export type ChatThreadPage = z.infer<typeof chatThreadPageSchema>;
export type ChatConversationUnreadResponse = z.infer<typeof chatConversationUnreadResponseSchema>;
export type ChatChannelResponse = z.infer<typeof chatChannelResponseSchema>;
export type ChatSpaceResponse = z.infer<typeof chatSpaceResponseSchema>;
export type ChatSpaceGroup = ChatSpaceResponse["groups"][number];
export type ChatSpaceCreateRequest = z.infer<typeof chatSpaceCreateRequestSchema>;
export type ChatSpaceNameRequest = z.infer<typeof chatSpaceNameRequestSchema>;
export type ChatSpaceUpdateRequest = z.infer<typeof chatSpaceUpdateRequestSchema>;
export type ChatSpaceOrganizationGroupsRequest = z.infer<typeof chatSpaceOrganizationGroupsRequestSchema>;
export type ChatChannelForm = z.infer<typeof chatChannelFormSchema>;
export type ChatSpaceForm = z.infer<typeof chatSpaceFormSchema>;
export type ChatSpaceGroupForm = z.infer<typeof chatSpaceGroupFormSchema>;
export type ChatSpaceLayoutRequest = z.infer<typeof chatSpaceLayoutRequestSchema>;
export type ChatSpaceLayoutResponse = z.infer<typeof chatSpaceLayoutResponseSchema>;
export type ChatUnreadResponse = z.infer<typeof chatUnreadResponseSchema>;
export type ChatMemberResponse = z.infer<typeof chatMemberResponseSchema>;
export type ChatDirectConversationResponse = z.infer<typeof chatDirectConversationResponseSchema>;
export type ChatGroupCreateRequest = z.infer<typeof chatGroupCreateRequestSchema>;
export type ChatMessageForwardRequest = z.infer<typeof chatMessageForwardRequestSchema>;
export type ChatReadReceiptResponse = z.infer<typeof chatReadReceiptResponseSchema>;
export type ChatReadReceiptsResponse = z.infer<typeof chatReadReceiptsResponseSchema>;
export type ChatReadReceiptSignal = z.infer<typeof chatReadReceiptSignalSchema>;
export type ChatMessageSignal = z.infer<typeof chatMessageSignalSchema>;
export type ChatThreadSignal = z.infer<typeof chatThreadSignalSchema>;
export type ChatReactionSignal = z.infer<typeof chatReactionSignalSchema>;
export type ChatPinSignal = z.infer<typeof chatPinSignalSchema>;
export type ChatTypingSignal = z.infer<typeof chatTypingSignalSchema>;
export type ChatPresenceSignal = z.infer<typeof chatPresenceSignalSchema>;
export type ChatChannelSignal = z.infer<typeof chatChannelSignalSchema>;
export type ChatSignal = z.infer<typeof chatSignalSchema>;
export type ChatUnreadSignal = z.infer<typeof chatUnreadSignalSchema>;
export type ChatThreadMembershipSignal = z.infer<typeof chatThreadMembershipSignalSchema>;
export type ChatUserSignal = z.infer<typeof chatUserSignalSchema>;

// ── UI-only Types ───────────────────────────────────────────────────

/**
 * A message of this tab that the server has not confirmed: `pending` while
 * the send runs, `failed` after it failed ("Not sent", with Retry and
 * Delete). It keeps everything needed to send again, so the text is never
 * lost.
 */
export interface ChatOutboxMessage {
  clientNonce: string;
  organizationId: string;
  channelId: string;
  /** Null for a message of the channel itself. */
  threadId: string | null;
  content: string;
  replyToMessageId: string | null;
  files: File[];
  createdAt: string;
  status: "pending" | "failed";
  /** The server's message of the last failure. */
  errorMessage: string | null;
  /** The error code of the last failure, for example `GEN_API_004`. */
  errorCode: string | null;
  /**
   * True when the last failure got no response at all (a network failure or
   * a timeout). Such a row is sent again by itself once the network is back;
   * a row the server refused waits for a manual Retry.
   */
  failedByNetwork: boolean;
}
