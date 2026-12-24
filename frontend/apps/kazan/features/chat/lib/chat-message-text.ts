import { replaceMentions, type MentionTokenTargetType } from "@oba/shared/lib/mention-tokens";
import { chatUserDisplayName } from "./render-chat-markdown";
import type { ChatMessageResponse } from "../schemas";

/** The translated names a one-line text uses for a target it cannot name. */
export interface ChatTextLabels {
  unknownMember: string;
  /** A ticket without a snapshot. */
  unknownTicket: string;
  /** Any other item; the chat has no names for those. */
  linkedItem: string;
}

/** The text of an item the message holds no name for, with the `#` that the chips and the server write too. */
function unnamedItemText(type: MentionTokenTargetType, labels: ChatTextLabels): string {
  return `#${type === "TICKET" ? labels.unknownTicket : labels.linkedItem}`;
}

/**
 * True for an entry the chat renders as a card and that changes only through
 * its own screen: a daily update or a shared pull request. Such an entry has
 * no text of its own, is not grouped with other messages, and cannot be
 * edited, deleted or given files in the chat.
 */
export function isChatEntryCard(message: Pick<ChatMessageResponse, "dailyUpdateId" | "pullRequestShareId">): boolean {
  return message.dailyUpdateId != null || message.pullRequestShareId != null;
}

/**
 * The paste-ready summary of a card entry, the same for every reader; empty
 * when its daily update or share is gone. Null for any other message.
 */
export function chatEntrySummary(message: ChatMessageResponse): string | null {
  if (message.dailyUpdateId != null) return message.dailyUpdate?.summaryText ?? "";
  if (message.pullRequestShareId != null) return message.pullRequestShare?.summaryText ?? "";
  return null;
}

/**
 * The readable text of a message with its line breaks kept: mention tokens
 * as `@Name`, ticket tokens as ticket keys, other items by their label, a
 * daily update or a shared pull request as its summary. Tokens inside code
 * stay literal, as they render.
 */
export function chatMessageText(message: ChatMessageResponse, labels: ChatTextLabels): string {
  const summary = chatEntrySummary(message);
  if (summary !== null) return summary;
  const usersById = new Map(Object.entries(message.users).map(([id, user]) => [id.toLowerCase(), user]));
  const keysById = new Map(
    message.ticketRefs.flatMap((ref) => (ref.ticketId ? [[ref.ticketId.toLowerCase(), ref.ticketKey] as const] : [])),
  );
  return replaceMentions(message.content, (target) => {
    if (target.kind === "broadcast") return `@${target.audience}`;
    if (target.kind === "user") return `@${chatUserDisplayName(usersById.get(target.id), labels.unknownMember)}`;
    const ticketKey = target.type === "TICKET" ? keysById.get(target.id) : undefined;
    return ticketKey ?? unnamedItemText(target.type, labels);
  });
}

/**
 * The server's snippet of a quoted message, ready to show. The server names
 * users and tickets in it but leaves the tokens of other items as written. A
 * user token is kept: the server already named every user, so it is plain text.
 */
export function chatSnippetText(snippet: string, labels: ChatTextLabels): string {
  return replaceMentions(snippet, (target, token) =>
    target.kind === "entity" ? unnamedItemText(target.type, labels) : token,
  );
}

export interface ChatPlainTextOptions {
  /** An attachment-only message reads as its file names; true by default. */
  withFileNames?: boolean;
}

/**
 * The readable text of a message on one line, for snippets: whitespace
 * collapsed, and an attachment-only message as its file names.
 */
export function chatMessagePlainText(
  message: ChatMessageResponse,
  labels: ChatTextLabels,
  { withFileNames = true }: ChatPlainTextOptions = {},
): string {
  const text = chatMessageText(message, labels).replace(/\s+/g, " ").trim();
  if (text || !withFileNames) return text;
  return message.attachments.map((attachment) => attachment.fileName).join(", ");
}

/** An opening fence with its language line, e.g. "```ts" before a line break. */
const FENCE_OPENING = /```[\w#+.-]*\n/g;
/** A markdown backslash escape; the escaped character is kept. */
const MARKDOWN_ESCAPE = /\\([\\`*_~<>[\]()#-])/g;
/** Emphasis delimiters, which a snippet drops. */
const EMPHASIS_DELIMITERS = /\*\*|__|~~/g;

/**
 * The start of a message as plain text, for the preview of a message link:
 * mentions as names, ticket tokens as keys, code and emphasis without their
 * markdown, and `<url>` without its brackets; cut at `max` characters with
 * an ellipsis.
 */
export function chatMessageSnippet(message: ChatMessageResponse, labels: ChatTextLabels, max: number): string {
  const text = chatMessageText(message, labels)
    .replace(MARKDOWN_ESCAPE, "$1")
    .replace(FENCE_OPENING, " ")
    .replace(/`+/g, "")
    .replace(EMPHASIS_DELIMITERS, "")
    .replace(/<(https?:\/\/[^\s<>]+)>/g, "$1")
    .replace(/\s+/g, " ")
    .trim();
  const readable = text || message.attachments.map((attachment) => attachment.fileName).join(", ");
  return readable.length > max ? `${readable.slice(0, max).trimEnd()}…` : readable;
}
