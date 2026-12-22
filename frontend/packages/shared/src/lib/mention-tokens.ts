// The grammar of mention tokens in a text, shared by the Oba web and mobile
// apps: a user `<@uuid>`, everyone `<@everyone>`, the members who are online
// `<@here>`, an entity `<#type:uuid>`, and a ticket in its older form
// `<#uuid>`. A token inside code is plain text, and so is a malformed token or
// one whose type name is unknown.
//
// The server decides who is mentioned, so this grammar must stay equal to the
// backend's: the patterns to `MentionConstant.java`, and the type names to the
// token targets of `MentionEntityType.java`.
//
// The IDs come from text that anyone can write, so they are unverified. Resolve
// them through the server before showing a label or a link.
//
// No React and no runtime import, so the mobile apps can use this module too.

import type { MentionEntityType } from "../features/mentions/schemas";

// A UUID in either case, because stored tokens may hold both.
const UUID_REGEX: string =
  "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";

// The exported patterns have no `g` or `y` flag: those keep a `lastIndex`
// between calls, which would make a shared pattern skip matches.

/**
 * A fenced block, up to its closing fence or the end of the text. The backend
 * writes that end as `\z`, which JavaScript lacks; `$` means the same as long
 * as the pattern has no `m` flag.
 */
export const FENCED_CODE_PATTERN: RegExp = /```[\s\S]*?(?:```|$)/;

/** An inline code span on one line, read after the fenced blocks are hidden. */
export const INLINE_CODE_PATTERN: RegExp = /`[^`\n]+`/;

/**
 * Every token form in one pattern, so matches keep the text order across forms.
 * Group 1 is the user ID, `everyone` or `here`; groups 2 and 3 are the type name
 * and ID of an entity; group 4 is the ticket ID of the older form. A match can
 * still name an unknown type.
 */
export const MENTION_TOKEN_PATTERN: RegExp = new RegExp(
  `<@(everyone|here|${UUID_REGEX})>|<#([a-z_]{1,32}):(${UUID_REGEX})>|<#(${UUID_REGEX})>`
);

const ALL_FENCED_CODE: RegExp = new RegExp(FENCED_CODE_PATTERN.source, "g");
const ALL_INLINE_CODE: RegExp = new RegExp(INLINE_CODE_PATTERN.source, "g");
const ALL_MENTION_TOKENS: RegExp = new RegExp(MENTION_TOKEN_PATTERN.source, "g");
const MENTION_TOKEN_AT: RegExp = new RegExp(MENTION_TOKEN_PATTERN.source, "y");

/** The entity types a token may name; a user has its own token form. */
export type MentionTokenTargetType = Exclude<MentionEntityType, "USER">;

/** What a token points at. IDs are lowercase and unverified. */
export type MentionTokenTarget =
  | { kind: "user"; id: string }
  | { kind: "broadcast"; audience: "everyone" | "here" }
  | { kind: "entity"; type: MentionTokenTargetType; id: string };

export interface MentionToken {
  /** Position of the first character of the token in the text. */
  start: number;
  /** Position just after the last character, so `text.slice(start, end)` is the token. */
  end: number;
  target: MentionTokenTarget;
}

// A Map and not an object: `constructor` and `__proto__` are possible type names
// in a text, and an object would find its inherited members under them.
const TOKEN_TARGET_TYPES: ReadonlyMap<string, MentionTokenTargetType> = new Map<
  string,
  MentionTokenTargetType
>([
  ["ticket", "TICKET"],
  ["compliance_policy", "COMPLIANCE_POLICY"],
  ["relation", "RELATION"],
  ["document", "DOCUMENT"],
  ["kalkan_page", "KALKAN_PAGE"],
]);

function blank(code: string): string {
  return " ".repeat(code.length);
}

/**
 * Hides code behind spaces of equal length, so positions stay those of the
 * original text. Fenced blocks go first, so that their backticks cannot open an
 * inline span.
 */
function maskCode(text: string): string {
  return text.replace(ALL_FENCED_CODE, blank).replace(ALL_INLINE_CODE, blank);
}

/** The target of a matched token, or null when no mentionable type has its type name. */
function readTarget(match: RegExpExecArray): MentionTokenTarget | null {
  const userTarget: string | undefined = match[1];
  const typeName: string | undefined = match[2];
  const entityId: string | undefined = match[3];
  const legacyTicketId: string | undefined = match[4];
  if (userTarget === "everyone" || userTarget === "here") {
    return { kind: "broadcast", audience: userTarget };
  }
  // IDs are lowercased because the backend treats both cases as the same ID.
  if (userTarget !== undefined) {
    return { kind: "user", id: userTarget.toLowerCase() };
  }
  if (typeName !== undefined && entityId !== undefined) {
    const type: MentionTokenTargetType | undefined = TOKEN_TARGET_TYPES.get(typeName);
    return type ? { kind: "entity", type, id: entityId.toLowerCase() } : null;
  }
  // The older form names no type and always means a ticket.
  if (legacyTicketId !== undefined) {
    return { kind: "entity", type: "TICKET", id: legacyTicketId.toLowerCase() };
  }
  return null;
}

function toMentionToken(match: RegExpExecArray): MentionToken | null {
  const target: MentionTokenTarget | null = readTarget(match);
  return target ? { start: match.index, end: match.index + match[0].length, target } : null;
}

/**
 * Every mention outside code, in text order. A repeated mention is returned each
 * time, because a renderer needs every occurrence.
 */
export function tokenizeMentions(text: string): MentionToken[] {
  const tokens: MentionToken[] = [];
  for (const match of maskCode(text).matchAll(ALL_MENTION_TOKENS)) {
    const token: MentionToken | null = toMentionToken(match);
    if (token) tokens.push(token);
  }
  return tokens;
}

/**
 * The token that starts exactly at `position`, or null. For a Markdown inline
 * rule, whose parser has already set code aside.
 *
 * It does not look at code, so a result does not prove that the server reads a
 * mention there; only `tokenizeMentions` on the full text follows the server.
 */
export function matchMentionTokenAt(text: string, position: number): MentionToken | null {
  // A sticky pattern reads a negative or NaN position as 0.
  if (!Number.isInteger(position) || position < 0) return null;
  MENTION_TOKEN_AT.lastIndex = position;
  const match: RegExpExecArray | null = MENTION_TOKEN_AT.exec(text);
  return match ? toMentionToken(match) : null;
}
