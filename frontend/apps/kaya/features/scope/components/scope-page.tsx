"use client";

import Link from "next/link";
import { usePathname, useSearchParams } from "next/navigation";
import { useTranslations } from "next-intl";
import type { ReactNode } from "react";

import { PageHeading } from "@oba/ui/sky/page-heading";
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from "@oba/ui/sky/tooltip";
import { EmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { RelativeTime, UserLink } from "@/components/common";
import { useMembers } from "@/features/members/hooks/use-members";
import { describeError } from "@/lib/api/error-text";
import { memberName } from "@/lib/identity/member-name";
import { useNow } from "@/lib/use-now";

import { useScopeContent, type ScopeContent } from "../hooks/use-scope-content";
import { useScope } from "../hooks/use-scope";
import { usePackEffective, useShowInherited } from "../hooks/use-effective";
import type { EffectiveItemResponse } from "../schemas";
import { useVersionDetails } from "@/features/versions/hooks/use-versions";
import { effectiveByItem, inheritedFiles, withInherited } from "./effective-items";
import { useDraftSession } from "@/features/versions/hooks/use-draft-session";
import { composeDraftFiles, fileOrigins, type FileOrigin } from "./scope-files";
import {
  LiveEditProvider,
  useGuardedLink,
  type DraftEdit,
} from "@/features/versions/components/draft-context";
import type { Scope, ScopeOptions } from "./scope-data";
import { scopeLabel } from "./scope-data";
import { newerRelease, scopeSourceLabel, scopeSourceText } from "./scope-source";
import { PackTree } from "./pack-tree";
import type { InheritedFilter } from "./list-toolbar";

export type ReadyScope = Extract<ScopeContent, { status: "ready" }> & {
  scope: Scope;
  options: ScopeOptions;
  /**
   * The member's open change of this scope's pack, or null when none is
   * open. While it is, `files` hold the change in place of the pack's files.
   */
  edit: DraftEdit | null;
  /** The override markers of the scope's files, by path; unmarked files are left out. */
  origins: ReadonlyMap<string, FileOrigin>;
  /**
   * A pack's items by item path (a file, or a skill directory ending in `/`),
   * own and inherited, with their override status and lock; empty for a
   * repository and while they load.
   */
  effective: ReadonlyMap<string, EffectiveItemResponse>;
  /** Whether a pack's inherited items are listed beside its own, each with its source pack. */
  inherited: boolean;
  /** "Show inherited" for the list's toolbar; null on a repository, which inherits nothing. */
  inheritedFilter: InheritedFilter | null;
};

const NO_ITEMS: readonly EffectiveItemResponse[] = [];

export type ScopePageProps = {
  title: string;
  /** A sentence, or a sentence with an info tip for a page whose kind needs explaining. */
  description: ReactNode;
  /** The page body for a scope whose files have loaded. */
  children: (ready: ReadyScope) => ReactNode;
  /**
   * "list" frames a page of a scope's items with its heading and pack tree;
   * "detail" frames one item's page in a single column,
   * since the item already names its scope and the list chose what is shown.
   */
  variant?: "list" | "detail";
};

/** The message keys of the empty state of a scope that holds nothing to show. */
const EMPTY_TEXTS: Readonly<
  Record<"no-release" | "unknown-pack", { title: string; description: string }>
> = {
  "no-release": { title: "noReleaseTitle", description: "noReleaseDescription" },
  "unknown-pack": { title: "unknownPackTitle", description: "unknownPackDescription" },
};

/**
 * Which release or version the page shows, with a way back to the newest
 * release. A list spells it out in a line; an item's page has a short label
 * that holds the whole source in its tooltip.
 */
function ScopeSource({ ready, compact = false }: { ready: ReadyScope; compact?: boolean }) {
  const t = useTranslations("scope");
  const tTime = useTranslations("time");
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const guard = useGuardedLink();
  const name = scopeLabel(ready.scope, ready.options);
  const text = scopeSourceText(t, tTime, ready, name);
  const newest = newerRelease(ready);
  const newestParams = new URLSearchParams(searchParams.toString());
  newestParams.delete("release");
  const newestLink = (
    <Link
      href={`${pathname}?${newestParams.toString()}`}
      onClick={guard}
      className="text-foreground underline underline-offset-2"
    >
      {t("source.showNewest")}
    </Link>
  );
  if (compact) {
    return (
      <>
        <TooltipProvider delayDuration={0}>
          <Tooltip>
            <TooltipTrigger asChild>
              <button
                type="button"
                className="text-muted-foreground hover:text-foreground focus-visible:ring-ring rounded-sm font-medium outline-none focus-visible:ring-2"
              >
                {scopeSourceLabel(t, ready, name)}
              </button>
            </TooltipTrigger>
            <TooltipContent className="max-w-xs">
              {text}
              {newest !== null && ` ${t("source.olderRelease", { newest })}`}
            </TooltipContent>
          </Tooltip>
        </TooltipProvider>
        {newest !== null && <span className="text-xs">{newestLink}</span>}
      </>
    );
  }
  return <ListSource ready={ready} text={text} newest={newest} newestLink={newestLink} />;
}

/**
 * The source line of a list, always shown so an admin knows which pack
 * version or repository release the items come from: the sentence, a link to
 * the change behind it, who proposed an approved pack version and when it
 * was approved, and the way back from an older release.
 */
function ListSource({
  ready,
  text,
  newest,
  newestLink,
}: {
  ready: ReadyScope;
  text: string;
  newest: number | null;
  newestLink: ReactNode;
}) {
  const t = useTranslations("scope");
  const tMember = useTranslations("memberName");
  const guard = useGuardedLink();
  const now = useNow(60_000);
  const members = useMembers();
  const names = new Map(
    (members.data?.data ?? []).map((member) => [member.userId, member.displayName])
  );
  const { version, release } = ready;
  const changeId = version?.id ?? release?.causeVersionId ?? null;
  const decidedAt = version?.status === "APPROVED" ? version.decidedAt : null;
  return (
    <p className="text-muted-foreground text-sm">
      {text}{" "}
      {version && decidedAt && (
        <>
          {t.rich("source.versionDecided", {
            proposer: () => (
              <UserLink
                userId={version.proposedBy}
                name={memberName(tMember, version.proposedBy, names)}
                className="text-foreground"
              />
            ),
            when: () => <RelativeTime value={decidedAt} now={now} />,
          })}{" "}
        </>
      )}
      {changeId !== null && (
        <Link
          href={`/changes/${encodeURIComponent(changeId)}`}
          onClick={guard}
          className="text-foreground underline underline-offset-2"
        >
          {version ? t("source.openVersion", { number: version.number }) : t("source.openCause")}
        </Link>
      )}
      {newest !== null && (
        <>
          {" "}
          {t("source.olderRelease", { newest })} {newestLink}
        </>
      )}
    </p>
  );
}

/**
 * The frame of the Rules, Skills, Guardrails and Conventions pages and of a
 * Rules file's page: title, the pack tree as the left column (on a list), and
 * the loading, error and empty states of the scope, so each page only
 * renders a loaded scope.
 */
export function ScopePage({ title, description, children, variant = "list" }: ScopePageProps) {
  const t = useTranslations("scope.page");
  const tScope = useTranslations("scope");
  const tApi = useTranslations("apiErrors");
  const list = variant === "list";
  const scopeState = useScope();
  const owners = scopeState.loading || scopeState.error !== null ? undefined : scopeState.owners;
  const session = useDraftSession(scopeState.scope, owners);
  // A draft is edited against the newest release, which its owner's current version composes.
  const content = useScopeContent(
    scopeState.scope,
    scopeState.owners,
    session.draftId === null ? scopeState.release : null
  );
  const [showInherited, setShowInherited] = useShowInherited();
  const packId = scopeState.scope?.kind === "PACK" ? scopeState.scope.packId : "";
  // The effective view follows the files shown: the open draft, else (null) the current version.
  const effective = usePackEffective(packId, session.draft?.id ?? null);
  const items = effective.data?.data ?? NO_ITEMS;
  const sourceVersionIds = showInherited
    ? [
        ...new Set(
          items.flatMap((item: EffectiveItemResponse) =>
            !item.own && item.sourceVersionId ? [item.sourceVersionId] : []
          )
        ),
      ]
    : [];
  const sources = useVersionDetails(sourceVersionIds);
  const sourceFailure = sources.find((query) => query.error !== null && query.data === undefined);

  let body: ReactNode;
  if (scopeState.error !== null) {
    body = (
      <LoadError
        title={t("scopeLoadFailed")}
        message={describeError(tApi, scopeState.error)}
        onRetry={scopeState.retry}
      />
    );
  } else if (scopeState.loading) {
    body = <TableLoading label={t("loading", { what: title.toLowerCase() })} />;
  } else if (scopeState.scope === null) {
    body = <EmptyState title={t("noScopeTitle")} description={t("noScopeDescription")} />;
  } else if (content.status === "error") {
    body = (
      <LoadError
        title={t("loadFailed", { what: title.toLowerCase() })}
        message={describeError(tApi, content.error)}
        onRetry={content.retry}
      />
    );
  } else if (content.status === "loading") {
    body = <TableLoading label={t("loading", { what: title.toLowerCase() })} />;
  } else if (content.status === "empty") {
    const empty = EMPTY_TEXTS[content.reason];
    body = <EmptyState title={t(empty.title)} description={t(empty.description)} />;
  } else {
    const edit: DraftEdit | null =
      session.draft && session.target
        ? { draft: session.draft, target: session.target, session }
        : null;
    const ownFiles = edit
      ? composeDraftFiles(content.files, edit.target.id, edit.draft)
      : content.files;
    const listInherited = packId !== "" && showInherited;
    const files = listInherited
      ? withInherited(
          ownFiles,
          inheritedFiles(
            items,
            sources.flatMap((query) => (query.data?.data ? [query.data.data] : []))
          )
        )
      : ownFiles;
    const ready: ReadyScope = {
      ...content,
      files,
      scope: scopeState.scope,
      options: scopeState.options,
      edit,
      origins: fileOrigins(tScope, files, content.owners),
      effective: effectiveByItem(items),
      inherited: listInherited,
      inheritedFilter:
        packId === ""
          ? null
          : {
              shown: showInherited,
              onChange: (shown: boolean) => void setShowInherited(shown || null),
            },
    };
    const readFailure =
      effective.error !== null && effective.data === undefined ? effective : sourceFailure;
    body = (
      <>
        {list ? (
          <ScopeSource ready={ready} />
        ) : (
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-sm">
            <ScopeSource ready={ready} compact />
          </div>
        )}
        {readFailure && (
          <LoadError
            title={t("inheritedLoadFailed")}
            message={describeError(tApi, readFailure.error)}
            onRetry={() => void readFailure.refetch()}
          />
        )}
        {children(ready)}
      </>
    );
  }

  if (!list) {
    return (
      <LiveEditProvider>
        <div className="flex min-w-0 flex-col gap-6">{body}</div>
      </LiveEditProvider>
    );
  }

  // The provider holds the pack tree as well, so a change of scope asks before it closes an unsaved edit.
  return (
    <LiveEditProvider>
      <div className="flex flex-col gap-6">
        <PageHeading title={title} description={description} />
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-[16rem_minmax(0,1fr)]">
          <aside className="lg:border-r lg:pr-4">
            {!scopeState.loading && scopeState.error === null && <PackTree state={scopeState} />}
          </aside>
          <div className="flex min-w-0 flex-col gap-6">{body}</div>
        </div>
      </div>
    </LiveEditProvider>
  );
}
