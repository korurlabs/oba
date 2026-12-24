"use client";

import * as React from "react";
import type { Editor } from "@tiptap/react";
import { useTranslations } from "next-intl";
import { Command, CommandGroup, CommandItem, CommandList } from "@oba/ui/components/command";
import { Popover, PopoverAnchor, PopoverContent } from "@oba/ui/components/popover";

import {
  MENTION_SEARCH_DEBOUNCE_MS,
  useMentionTargets,
} from "../features/mentions/hooks/use-mentions";
import { isAccessRefused } from "../features/mentions/lib/access-refused";
import { MENTION_TYPE_ICONS } from "../features/mentions/lib/mention-type";
import {
  mentionSearchSchema,
  type MentionEntityType,
  type MentionTarget,
} from "../features/mentions/schemas";
import { useOrganizationId } from "../features/organizations/hooks/use-organization-id";
import { useDebounce } from "../hooks/use-debounce";
import { useMarkdownEditorComponents } from "./markdown-editor-components";
import { entityMentionTarget } from "./markdown-editor-mention";
import {
  closeMentionSuggestion,
  MENTION_TRIGGER_TYPES,
  type ActiveMentionSuggestion,
  type MentionKeyHandler,
  type MentionTrigger,
} from "./markdown-editor-mention-suggestions";

/** The most rows per type. Items get fewer, so that one type cannot fill the list. */
const ROWS_PER_TYPE: Record<MentionTrigger, number> = { "@": 10, "#": 5 };

const LIST_KEYS = ["ArrowUp", "ArrowDown", "Enter"];

type ListState = "noOrganization" | "hint" | "loading" | "error" | "empty" | "rows";

interface MentionSuggestionListProps {
  editor: Editor;
  suggestion: ActiveMentionSuggestion;
  /** Filled while the list is shown, so that the editor can offer it each key first. */
  keyHandler: React.RefObject<MentionKeyHandler | null>;
}

/**
 * The members or items that match the text after `@` or `#`. The focus stays in
 * the editor, which hands the keys of the list over through `keyHandler`.
 */
export function MentionSuggestionList({
  editor,
  suggestion,
  keyHandler: keyHandlerRef,
}: MentionSuggestionListProps): React.JSX.Element {
  const t = useTranslations("mentions");
  const tShared = useTranslations();
  const { Button } = useMarkdownEditorComponents();
  const organizationId = useOrganizationId() ?? "";
  const { trigger, query } = suggestion;
  const types = MENTION_TRIGGER_TYPES[trigger];
  const search = query.trim();

  // The error is deliberately not logged: its cause carries the request with the
  // member's bearer token.
  const { data, error, isError, isFetching, isLoading, refetch } = useMentionTargets(
    organizationId,
    { search, types, amount: ROWS_PER_TYPE[trigger] }
  );
  // Stays after the query hook, whose own timer must fire first. Until then the
  // hook returns the rows of the earlier text and does not say so.
  const { debouncedValue: settledSearch } = useDebounce(search, MENTION_SEARCH_DEBOUNCE_MS);

  const rows = (data ?? []).filter(
    (row) =>
      types.some((type) => type === row.type) &&
      entityMentionTarget(row.type.toLowerCase(), row.id) !== null
  );

  let state: ListState = "rows";
  if (organizationId === "") state = "noOrganization";
  else if (!mentionSearchSchema.safeParse(search).success) state = "hint";
  else if (settledSearch !== search || isLoading) state = "loading";
  else if (isError) state = "error";
  else if (!data) state = "loading";
  else if (rows.length === 0) state = "empty";

  const commandRef = React.useRef<HTMLDivElement>(null);
  React.useLayoutEffect(() => {
    keyHandlerRef.current = (event) => {
      // An Enter that ProseMirror builds itself on iOS has no modifier fields.
      const hasModifier = event.shiftKey || event.ctrlKey || event.altKey || event.metaKey;
      const isComposing = event.isComposing || event.keyCode === 229;
      if (!LIST_KEYS.includes(event.key) || hasModifier || isComposing) return false;

      // A key can arrive before the last typed character is drawn. The rows on
      // screen then belong to the earlier text, and Enter must not pick one.
      const typedText = editor.state.selection.$from.nodeBefore?.text ?? "";
      const isOutdated = !typedText.endsWith(trigger + query);
      if (state === "loading" || isOutdated) return event.key === "Enter";
      if (state !== "rows") return false;

      commandRef.current?.dispatchEvent(
        new KeyboardEvent("keydown", { key: event.key, bubbles: true, cancelable: true })
      );
      return true;
    };
    return () => {
      keyHandlerRef.current = null;
    };
  }, [editor, keyHandlerRef, query, state, trigger]);

  // Built while rendering, because the anchor reads it in an effect that runs
  // before those of this component. A new object per suggestion also makes the
  // popover measure again when the typed text moves to another line.
  const lastRect = React.useRef<DOMRect | null>(null);
  const anchorRef = React.useMemo(() => {
    const contextElement = editor.view.dom;
    const getBoundingClientRect = () => {
      lastRect.current = suggestion.clientRect() ?? lastRect.current;
      return lastRect.current ?? contextElement.getBoundingClientRect();
    };
    return { current: { getBoundingClientRect, contextElement } };
  }, [editor, suggestion]);

  const label = t(trigger === "@" ? "suggestions.users" : "suggestions.items");
  return (
    <Popover
      open
      onOpenChange={(open) => {
        if (!open) closeMentionSuggestion(editor, trigger);
      }}
    >
      <PopoverAnchor virtualRef={anchorRef} />
      <PopoverContent
        align="start"
        collisionPadding={16}
        aria-label={label}
        className="w-[min(20rem,calc(100vw-2rem))] p-0"
        onOpenAutoFocus={(event) => event.preventDefault()}
        onCloseAutoFocus={(event) => event.preventDefault()}
        // A press on the list would take the focus from the editor, which closes the list.
        onMouseDown={(event) => event.preventDefault()}
        onInteractOutside={(event) => {
          if (editor.view.dom.contains(event.target as Node)) event.preventDefault();
        }}
        // The scroll lock of a surrounding dialog would cancel the scrolling of the list.
        onWheel={(event) => event.stopPropagation()}
        // The keys handed to the list must not reach a surrounding form as well.
        onKeyDown={(event) => event.stopPropagation()}
      >
        {state === "rows" && (
          <MentionRows
            key={settledSearch}
            editor={editor}
            commandRef={commandRef}
            label={label}
            trigger={trigger}
            rows={rows}
            onPick={suggestion.pick}
          />
        )}
        {state === "hint" && (
          <p className="text-muted-foreground p-3 text-sm">{t("suggestions.hint")}</p>
        )}
        {(state === "loading" || state === "empty") && (
          <p role="status" className="text-muted-foreground p-3 text-sm">
            {state === "loading" ? t("loading") : tShared("noResults")}
          </p>
        )}
        {(state === "error" || state === "noOrganization") && (
          <div role="alert" className="flex flex-wrap items-center gap-2 p-3">
            <p className="text-destructive text-sm">{t("suggestions.error")}</p>
            {state === "error" && !isAccessRefused(error) && (
              <Button
                type="button"
                variant="ghost"
                size="sm"
                disabled={isFetching}
                onClick={() => void refetch()}
              >
                {t("retry")}
              </Button>
            )}
          </div>
        )}
      </PopoverContent>
    </Popover>
  );
}

interface MentionRowsProps {
  editor: Editor;
  commandRef: React.RefObject<HTMLDivElement | null>;
  label: string;
  trigger: MentionTrigger;
  rows: MentionTarget[];
  onPick: (row: MentionTarget) => void;
}

/** The rows of one search text. Its key is that text, so a new answer starts at its first row. */
function MentionRows({
  editor,
  commandRef,
  label,
  trigger,
  rows,
  onPick,
}: MentionRowsProps): React.JSX.Element {
  const t = useTranslations("mentions");
  const [activeValue, setActiveValue] = React.useState("");
  const listRef = React.useRef<HTMLDivElement>(null);

  // The focus stays in the editor, so the editor names the list and the active row.
  React.useEffect(() => {
    const textbox = editor.view.dom;
    const list = listRef.current;
    // Found by its value: `aria-selected` can still be on the previous row here.
    const option = list?.querySelector(`[role="option"][data-value="${activeValue}"]`);
    if (list) textbox.setAttribute("aria-controls", list.id);
    if (option) textbox.setAttribute("aria-activedescendant", option.id);
    return () => {
      textbox.removeAttribute("aria-controls");
      textbox.removeAttribute("aria-activedescendant");
    };
  }, [activeValue, editor]);

  const renderGroup = (type: MentionEntityType) => {
    const rowsOfType = rows.filter((row) => row.type === type);
    if (rowsOfType.length === 0) return null;
    const Icon = MENTION_TYPE_ICONS[type];
    return (
      <CommandGroup key={type} heading={trigger === "#" ? t(`types.${type}`) : undefined}>
        {rowsOfType.map((row) => (
          <CommandItem key={row.id} value={`${type}:${row.id}`} onSelect={() => onPick(row)}>
            <Icon aria-hidden />
            <span className="min-w-0 truncate">{row.label}</span>
          </CommandItem>
        ))}
      </CommandGroup>
    );
  };

  return (
    <Command
      ref={commandRef}
      shouldFilter={false}
      value={activeValue}
      onValueChange={setActiveValue}
    >
      <CommandList
        ref={listRef}
        label={label}
        className="max-h-[min(300px,var(--radix-popover-content-available-height))] overscroll-contain"
      >
        {MENTION_TRIGGER_TYPES[trigger].map(renderGroup)}
      </CommandList>
    </Command>
  );
}
