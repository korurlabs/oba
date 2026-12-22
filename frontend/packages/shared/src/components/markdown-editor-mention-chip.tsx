"use client";

import * as React from "react";
import { NodeViewWrapper, useEditorState } from "@tiptap/react";
import type { Editor, ReactNodeViewProps } from "@tiptap/react";
import { useTranslations } from "next-intl";
import { cn } from "@oba/ui/lib/utils";

import { appPathUrl } from "../features/inbox/lib/app-path-url";
import { useResolveMentions } from "../features/mentions/hooks/use-mentions";
import { isAccessRefused } from "../features/mentions/lib/access-refused";
import type { MentionTarget } from "../features/mentions/schemas";
import { useOrganizationId } from "../features/organizations/hooks/use-organization-id";
import { useMarkdownEditorComponents } from "./markdown-editor-components";
import { collectMentionKeys, entityMentionTarget } from "./markdown-editor-mention";

/** The most distinct targets one text resolves, so that a hostile text cannot flood the server. */
export const MENTION_RESOLVE_MAX_TARGETS = 500;

interface MentionAnswers {
  /** The answers of the server, by type and id. */
  targets: ReadonlyMap<string, MentionTarget>;
  /** What a chip without an answer says: only `restricted` is a statement about access. */
  missing: "loading" | "notLoaded" | "restricted";
}

/**
 * A context rather than props, because Tiptap renders the chips itself. It
 * portals them under `EditorContent`, so they still see the context and update
 * when the answer arrives, although their node did not change.
 */
const MentionAnswersContext = React.createContext<MentionAnswers>({
  targets: new Map(),
  missing: "restricted",
});

/**
 * Asks once for all chips of an editor what the current member may see of them.
 * It goes around `EditorContent`, and only once the editor exists.
 */
export function MentionTargetsProvider({
  editor,
  children,
}: React.PropsWithChildren<{ editor: Editor }>): React.JSX.Element {
  const t = useTranslations("mentions");
  const { Button } = useMarkdownEditorComponents();
  const organizationId = useOrganizationId() ?? "";
  // Reads the given editor and not the snapshot, which stays on the earlier
  // editor until a transaction. The default comparison of `useEditorState` is
  // by content, so typing that leaves the targets equal renders nothing again.
  const selectKeys = React.useCallback(
    () => collectMentionKeys(editor.state.doc, MENTION_RESOLVE_MAX_TARGETS),
    [editor]
  );
  const keys = useEditorState({ editor, selector: selectKeys });
  // After a failure no chip shows a label, also when an earlier answer is still
  // held. The error is deliberately not logged: its cause carries the request
  // with the member's bearer token.
  const { data, error, isError, isFetching, isPending, isPlaceholderData, refetch } =
    useResolveMentions(organizationId, keys);
  // A retry cannot help a member without access, so a refusal is no failure here.
  const hasFailed = isError && !isAccessRefused(error);
  const isLoading = isPending || isPlaceholderData || (!isError && !data && isFetching);
  const missing = hasFailed ? "notLoaded" : isLoading ? "loading" : "restricted";
  const answers = React.useMemo<MentionAnswers>(() => {
    const shown = isError ? [] : (data ?? []);
    return {
      targets: new Map(shown.map((answer) => [`${answer.type}:${answer.id}`, answer])),
      missing,
    };
  }, [data, isError, missing]);
  return (
    <MentionAnswersContext.Provider value={answers}>
      {hasFailed && (
        <div role="alert" className="flex flex-wrap items-center gap-2 p-2">
          <p className="text-destructive text-sm">{t("loadError")}</p>
          <Button
            type="button"
            variant="ghost"
            size="sm"
            disabled={isFetching}
            onClick={() => void refetch()}
          >
            {t("retry")}
          </Button>
        </div>
      )}
      {children}
    </MentionAnswersContext.Provider>
  );
}

const CHIP_CLASS = "bg-muted text-foreground rounded box-decoration-clone px-1 break-words";

/** An author can put a link around a chip; a click on the chip must not open it. */
function cancelSurroundingLink(event: React.MouseEvent): void {
  event.preventDefault();
}

/**
 * One mention, as the server describes it to the current member. Without an
 * answer it says nothing about the item, not even its type: the attributes come
 * from content that anyone can write, and the member may not have access.
 */
export function MentionChip({ type, id }: { type: unknown; id: unknown }): React.JSX.Element {
  const t = useTranslations("mentions");
  const { targets, missing } = React.useContext(MentionAnswersContext);
  const target = entityMentionTarget(type, id);
  const typeName = target?.kind === "entity" ? target.type : "USER";
  const answer = target ? targets.get(`${typeName}:${target.id}`) : undefined;

  const content = answer ? answer.label : t(target ? missing : "restricted");
  let href: string | null = null;
  // A member has no page, whatever the answer holds.
  if (answer?.app && typeName !== "USER") href = appPathUrl(answer.app, answer.path);

  if (href === null) {
    return (
      <span
        className={cn(CHIP_CLASS, "cursor-default", !answer && "text-muted-foreground")}
        onClick={cancelSurroundingLink}
        onAuxClick={cancelSurroundingLink}
      >
        {content}
      </span>
    );
  }
  // A new tab, so that a click cannot drop unsaved text. Not draggable, because
  // dropping the link into the text would store the label.
  return (
    <a
      href={href}
      target="_blank"
      rel="noopener noreferrer"
      draggable={false}
      className={cn(CHIP_CLASS, "text-primary underline-offset-2 hover:underline")}
    >
      {content}
    </a>
  );
}

/** The chip inside the editor. The picked label in `node.attrs` is never shown. */
export function MentionChipNodeView({ node }: ReactNodeViewProps): React.JSX.Element {
  return (
    <NodeViewWrapper as="span">
      <MentionChip type={node.attrs.type} id={node.attrs.id} />
    </NodeViewWrapper>
  );
}
