import type { RefObject } from "react";
import type { Editor, Range } from "@tiptap/core";
import type { MentionOptions } from "@tiptap/extension-mention";
import { PluginKey, type EditorState, type Transaction } from "@tiptap/pm/state";
import { exitSuggestion, type SuggestionProps } from "@tiptap/suggestion";

import type { MentionEntityType, MentionTarget } from "../features/mentions/schemas";
import { EntityMention, entityMentionTarget } from "./markdown-editor-mention";

/** The character that opens a list: `@` for members, `#` for items. */
export type MentionTrigger = "@" | "#";

/**
 * What each trigger searches for. The item types are written out, so that a new
 * type is offered only once someone decides that it belongs in the list.
 */
export const MENTION_TRIGGER_TYPES: Record<MentionTrigger, MentionEntityType[]> = {
  "@": ["USER"],
  "#": ["TICKET", "COMPLIANCE_POLICY", "RELATION", "DOCUMENT", "KALKAN_PAGE"],
};

/** An open suggestion: the text typed after the trigger, its place and how to insert a row. */
export interface ActiveMentionSuggestion {
  trigger: MentionTrigger;
  query: string;
  clientRect: () => DOMRect | null;
  pick: (row: MentionTarget) => void;
}

/** Returns true when the list used the key, so that the editor does not. */
export type MentionKeyHandler = (event: KeyboardEvent) => boolean;

export interface MentionSuggestionOptions {
  /** Called when a suggestion opens and again on every change of it. */
  onOpen: (active: ActiveMentionSuggestion) => void;
  /**
   * Names the trigger, because a caret that jumps from one suggestion to another
   * can open the second before the first closes.
   */
  onClose: (trigger: MentionTrigger) => void;
  /** The keys of the open list; read through a ref, so the editor is built once. */
  keyHandler: RefObject<MentionKeyHandler | null>;
}

const PLUGIN_KEYS: Record<MentionTrigger, PluginKey> = {
  "@": new PluginKey("userMentionSuggestion"),
  "#": new PluginKey("itemMentionSuggestion"),
};

interface AllowProps {
  editor: Editor;
  state: EditorState;
  range: Range;
}

/** A suggestion opens only for someone who is writing, and only where a chip can stand. */
function allowSuggestion({ editor, state, range }: AllowProps): boolean {
  // Without the focus nobody is writing here, and an open list goes away.
  if (!editor.isFocused) return false;

  const { parent } = state.doc.resolve(range.from);
  if (parent.type.spec.code) return false;

  // The whole range is read: the marks at its start are those of the text before
  // the trigger, which misses inline code that begins with the trigger.
  const isInlineCode = Object.values(state.schema.marks).some(
    (mark) => mark.spec.code && state.doc.rangeHasMark(range.from, range.to, mark)
  );
  if (isInlineCode) return false;

  const chipType = state.schema.nodes[EntityMention.name];
  return !!chipType && !!parent.type.contentMatch.matchType(chipType);
}

/**
 * Stored text can end in ` @name`. Loading it or focusing the editor must not search
 * for that name on behalf of a reader who typed nothing, so a list opens only when the
 * user changes the text or moves the caret.
 */
function isUserChange(editor: Editor, transaction: Transaction, trigger: MentionTrigger): boolean {
  // A plugin can add its own change to loaded text, such as an empty last line.
  const source: Transaction = transaction.getMeta("appendedTransaction") ?? transaction;
  // Set when a value from outside replaces the text.
  if (source.getMeta("preventUpdate")) return false;

  // Any other change, such as a scroll, leaves an open list as it is.
  const isOpen = !!PLUGIN_KEYS[trigger].getState(editor.state)?.active;
  return source.docChanged || source.selectionSet || isOpen;
}

/** Replaces the typed text with a chip. The label of the row never enters the document. */
function insertMention(editor: Editor, range: Range, row: MentionTarget): void {
  const type = row.type.toLowerCase();
  const target = entityMentionTarget(type, row.id);
  if (!editor.isEditable || !target) return;

  // A space that already follows is replaced by the one that follows the chip.
  const nodeAfter = editor.state.doc.resolve(range.to).nodeAfter;
  const to = nodeAfter?.text?.startsWith(" ") ? range.to + 1 : range.to;
  editor
    .chain()
    .focus()
    .insertContentAt({ from: range.from, to }, [
      { type: EntityMention.name, attrs: { type, id: target.id } },
      { type: "text", text: " " },
    ])
    .run();
}

/** The `@` and `#` suggestions of the mention chip. They fetch and draw nothing themselves. */
export function mentionSuggestions({
  onOpen,
  onClose,
  keyHandler,
}: MentionSuggestionOptions): MentionOptions["suggestions"] {
  const suggestionFor = (trigger: MentionTrigger): MentionOptions["suggestions"][number] => {
    const open = ({ query, clientRect, command }: SuggestionProps) =>
      onOpen({ trigger, query, clientRect: () => clientRect?.() ?? null, pick: command });
    return {
      char: trigger,
      pluginKey: PLUGIN_KEYS[trigger],
      allow: allowSuggestion,
      shouldShow: ({ editor, transaction }) => isUserChange(editor, transaction, trigger),
      items: () => [],
      // The library types a picked row as the attributes of its own mention node.
      command: ({ editor, range, props }) => insertMention(editor, range, props as MentionTarget),
      render: () => ({
        onStart: open,
        onUpdate: open,
        onExit: () => onClose(trigger),
        onKeyDown: ({ event }) => keyHandler.current?.(event) ?? false,
      }),
    };
  };
  return [suggestionFor("@"), suggestionFor("#")];
}

/** Closes the list and keeps the typed text, as Escape does. */
export function closeMentionSuggestion(editor: Editor, trigger: MentionTrigger): void {
  exitSuggestion(editor.view, PLUGIN_KEYS[trigger]);
}
