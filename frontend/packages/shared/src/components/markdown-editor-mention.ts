import Mention from "@tiptap/extension-mention";
import type { Node as ProseMirrorNode } from "@tiptap/pm/model";

import type { MentionKey } from "../features/mentions/schemas";
import { matchMentionTokenAt, type MentionTokenTarget } from "../lib/mention-tokens";

const ENTITY_MENTION_NAME = "entityMention";

/**
 * A chip as plain text: one character, because a chip has size 1 and Tiptap's
 * input rules and the `/link` command turn text lengths into positions.
 */
const CHIP_TEXT = "\uFFFC";

export interface EntityMentionAttributes {
  /** `user`, or the type name as a token writes it, such as `kalkan_page`. */
  type: string | null;
  id: string | null;
  /** The name the author picked. Never stored, read from content or shown. */
  label: string | null;
}

/** What a chip can stand for: a member or an item, never `@everyone` or `@here`. */
export type EntityMentionTarget = Exclude<MentionTokenTarget, { kind: "broadcast" }>;

/** The part of tiptap-markdown's serializer state that the chip uses. */
interface MentionMarkdownSerializerState {
  write(content: string): void;
  /** The emphasis marks written so far; one without an `end` is still open. */
  inlines?: { start: number; end?: number }[];
}

/** The parts of markdown-it that the chip uses. */
interface MarkdownInlineState {
  readonly src: string;
  readonly posMax: number;
  pos: number;
  push(type: string, tag: string, nesting: 0): { meta: unknown };
}

interface MarkdownParserInstance {
  inline: { ruler: { before(next: string, name: string, rule: typeof mentionInlineRule): void } };
  renderer: { rules: Record<string, unknown> };
}

/**
 * The target of a chip's attributes, or null when they name none. The token
 * grammar decides, so there is no second list of types or pattern for ids.
 */
export function entityMentionTarget(type: unknown, id: unknown): EntityMentionTarget | null {
  if (typeof type !== "string" || typeof id !== "string") return null;
  const candidate = type === "user" ? `<@${id}>` : `<#${type}:${id}>`;
  const token = matchMentionTokenAt(candidate, 0);
  if (token?.end !== candidate.length || token.target.kind === "broadcast") return null;
  return token.target;
}

function targetTypeName(target: EntityMentionTarget): string {
  return target.kind === "user" ? "user" : target.type.toLowerCase();
}

export function entityMentionToken(target: EntityMentionTarget): string {
  return target.kind === "user" ? `<@${target.id}>` : `<#${targetTypeName(target)}:${target.id}>`;
}

/** The first `limit` distinct targets of the chips in a document, in document order. */
export function collectMentionKeys(doc: ProseMirrorNode, limit: number): MentionKey[] {
  const keys = new Map<string, MentionKey>();
  doc.descendants((node) => {
    if (keys.size >= limit) return false;
    if (node.type.name !== ENTITY_MENTION_NAME) return true;
    const target = entityMentionTarget(node.attrs.type, node.attrs.id);
    if (target) {
      const type = target.kind === "user" ? "USER" : target.type;
      keys.set(`${type}:${target.id}`, { type, id: target.id });
    }
    return false;
  });
  return [...keys.values()];
}

function mentionInlineRule(state: MarkdownInlineState, silent: boolean): boolean {
  const token = matchMentionTokenAt(state.src, state.pos);
  if (!token || token.end > state.posMax || token.target.kind === "broadcast") return false;
  if (!silent) state.push(ENTITY_MENTION_NAME, "", 0).meta = token.target;
  state.pos = token.end;
  return true;
}

/** The target comes from the token grammar, so its values need no HTML escaping. */
function renderMentionSpan(tokens: { meta: unknown }[], index: number): string {
  const target = tokens[index]?.meta as EntityMentionTarget;
  return `<span data-type="${ENTITY_MENTION_NAME}" data-id="${target.id}" data-entity-type="${targetTypeName(target)}"></span>`;
}

/** tiptap-markdown runs `setup` on every parse, with the same parser each time. */
const preparedParsers = new WeakSet<MarkdownParserInstance>();

function setupMentionParser(parser: MarkdownParserInstance): void {
  if (preparedParsers.has(parser)) return;
  preparedParsers.add(parser);
  parser.inline.ruler.before("autolink", ENTITY_MENTION_NAME, mentionInlineRule);
  parser.renderer.rules[ENTITY_MENTION_NAME] = renderMentionSpan;
}

function serializeMention(state: MentionMarkdownSerializerState, node: ProseMirrorNode): void {
  const target = entityMentionTarget(node.attrs.type, node.attrs.id);
  if (!target) return;
  // When emphasis closes, tiptap-markdown moves its delimiters until they are
  // valid Markdown, also into a token. It skips emphasis that starts at 0.
  for (const inline of state.inlines ?? []) {
    if (inline.end === undefined) inline.start = 0;
  }
  state.write(entityMentionToken(target));
}

/**
 * Without its own `parseHTML`, Tiptap reads the plain HTML attribute of the same
 * name, and a plain `id` or `type` would then replace the validated value.
 */
const UNPARSED_ATTRIBUTE = { default: null, rendered: false, parseHTML: () => null };

/**
 * A mention token as a chip. Stored content is Markdown with raw HTML that
 * anyone can write, so a chip exists only for a target the token grammar
 * accepts, and it is saved as that token alone.
 */
export const EntityMention = Mention.extend({
  name: ENTITY_MENTION_NAME,

  addAttributes() {
    return { type: UNPARSED_ATTRIBUTE, id: UNPARSED_ATTRIBUTE, label: UNPARSED_ATTRIBUTE };
  },

  parseHTML() {
    return [
      {
        tag: `span[data-type="${ENTITY_MENTION_NAME}"]`,
        getAttrs: ({ dataset }) => {
          const target = entityMentionTarget(dataset.entityType, dataset.id);
          return target ? { type: targetTypeName(target), id: target.id } : false;
        },
      },
    ];
  },

  renderHTML({ node }) {
    const target = entityMentionTarget(node.attrs.type, node.attrs.id);
    const attributes = { "data-type": ENTITY_MENTION_NAME };
    if (!target) return ["span", attributes];
    return [
      "span",
      { ...attributes, "data-id": target.id, "data-entity-type": targetTypeName(target) },
      entityMentionToken(target),
    ];
  },

  renderText: () => CHIP_TEXT,

  // Tiptap calls this for every node, with that node's name as `this.name`.
  // Without a leaf text, a table cell that holds only a chip is saved empty.
  extendNodeSchema: (extension) =>
    extension.name === ENTITY_MENTION_NAME ? { leafText: () => CHIP_TEXT } : {},

  addStorage() {
    return { markdown: { serialize: serializeMention, parse: { setup: setupMentionParser } } };
  },

  // The base extension always registers an `@` suggestion.
  addProseMirrorPlugins: () => [],
  // Backspace otherwise puts the trigger character where the chip was.
}).configure({ deleteTriggerWithBackspace: true });
