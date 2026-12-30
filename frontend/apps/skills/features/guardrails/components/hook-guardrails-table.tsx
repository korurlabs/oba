"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useTranslations } from "next-intl";
import type { MouseEvent, ReactNode } from "react";

import { ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { useCurrentQuery } from "@/features/rules/components/file-detail";
import { ruleDetailHref } from "@/features/rules/components/rule-links";
import type { ReadyScope } from "@/features/scope/components";
import type { ScopeFile } from "@/features/scope/components/scope-files";
import { useConfirmLeave, useGuardedLink } from "@/features/versions/components/draft-context";
import { describeError } from "@/lib/api/error-text";

import { GUARDRAIL_VERSIONS_MAX, useGuardrails } from "../hooks/use-guardrails";
import { versionIdsOf } from "./guardrail-cards";
import { guardrailFiles } from "./guardrail-files";
import { guardrailDetailHref } from "./guardrail-links";
import {
  filterHookGuardrailRows,
  hookGuardrailRows,
  scriptsNoHookRuns,
  type HookGuardrailRow,
} from "./hook-guardrail-rows";

export type HookGuardrailsTableProps = {
  /** The rows in session order, after the search. */
  rows: readonly HookGuardrailRow[];
  /** The scope's files, to link a script the scope holds. */
  files: readonly ScopeFile[];
};

/**
 * The hook guardrails as a table: the technical name, when the hook runs in
 * plain words, the script Skills runs and the providers that run it. A row
 * opens the guardrail's page; the script links to its own page when the
 * scope holds it.
 */
export function HookGuardrailsTable({ rows, files }: HookGuardrailsTableProps) {
  const t = useTranslations("guardrails.hooks");
  const router = useRouter();
  const current = useCurrentQuery();
  const guard = useGuardedLink();
  const confirmLeave = useConfirmLeave();
  const held = new Set(files.map((file: ScopeFile) => file.path));

  return (
    <Table aria-label={t("label")}>
      <TableHeader>
        <TableRow>
          <TableHead>{t("technicalName")}</TableHead>
          <TableHead>{t("when")}</TableHead>
          <TableHead>{t("skillsRuns")}</TableHead>
          <TableHead>{t("provider")}</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {rows.map((row: HookGuardrailRow) => {
          const href = guardrailDetailHref("HOOK", row.path, current);
          return (
            <TableRow
              key={row.path}
              className="cursor-pointer align-top"
              onClick={(event: MouseEvent<HTMLTableRowElement>) => {
                // A link navigates by itself; the rest of the row opens the guardrail.
                if ((event.target as HTMLElement).closest("a")) return;
                if (confirmLeave()) router.push(href);
              }}
            >
              <TableCell className="max-w-xs whitespace-normal">
                <Link
                  href={href}
                  onClick={guard}
                  className="font-mono text-xs break-all hover:underline"
                >
                  {row.technicalName}
                </Link>
              </TableCell>
              <TableCell className="max-w-sm break-words whitespace-normal">
                {row.sentence}
              </TableCell>
              <TableCell className="max-w-xs whitespace-normal">
                {held.has(row.scriptPath) ? (
                  <Link
                    href={ruleDetailHref("hooks", row.scriptPath, current)}
                    onClick={guard}
                    className="font-mono text-xs break-all hover:underline"
                  >
                    {row.script}
                  </Link>
                ) : (
                  <span className="font-mono text-xs break-all">{row.script}</span>
                )}
              </TableCell>
              <TableCell className="text-muted-foreground whitespace-nowrap">
                {row.providers}
              </TableCell>
            </TableRow>
          );
        })}
      </TableBody>
    </Table>
  );
}

/** The hook scripts under the table, each linked to its own page. */
function ScriptList({ label, scripts }: { label: string; scripts: readonly ScopeFile[] }) {
  const current = useCurrentQuery();
  const guard = useGuardedLink();
  if (scripts.length === 0) return null;
  return (
    <div className="flex flex-col gap-1 text-sm">
      <p className="text-muted-foreground">{label}</p>
      <ul className="flex flex-col gap-1">
        {scripts.map((file: ScopeFile) => (
          <li key={file.path}>
            <Link
              href={ruleDetailHref("hooks", file.path, current)}
              onClick={guard}
              className="font-mono text-xs break-all hover:underline"
            >
              {file.path}
            </Link>
          </li>
        ))}
      </ul>
    </div>
  );
}

export type HookGuardrailsTabProps = {
  ready: ReadyScope;
  /** The tab's search. */
  search: string;
  onClearSearch: () => void;
  /** The create button of the tab; null on a read only scope. */
  create: ReactNode;
};

/**
 * The Rules page's Hooks tab: the hook guardrails of the scope, read from the
 * versions that hold its guardrail files, and the hook scripts no guardrail
 * runs.
 */
export function HookGuardrailsTab({
  ready,
  search,
  onClearSearch,
  create,
}: HookGuardrailsTabProps) {
  const t = useTranslations("guardrails");
  const tApi = useTranslations("apiErrors");
  const tList = useTranslations("listParts");
  const versionIds = versionIdsOf(guardrailFiles(ready.files));
  const tooMany = versionIds.length > GUARDRAIL_VERSIONS_MAX;
  const query = useGuardrails(versionIds);
  const rows = hookGuardrailRows(t, ready.files, query.data?.data ?? []);
  const visible = filterHookGuardrailRows(rows, search);
  const loading = versionIds.length > 0 && !tooMany && query.isPending;

  if (tooMany) {
    return (
      <div className="flex flex-col gap-4">
        <p className="text-muted-foreground text-sm">
          {t("hooks.tooManyVersions", { max: GUARDRAIL_VERSIONS_MAX })}
        </p>
        <ScriptList label={t("hooks.scripts")} scripts={scriptsNoHookRuns(ready.files, [])} />
      </div>
    );
  }
  if (query.error !== null) {
    return (
      <LoadError
        title={t("hooks.loadFailed")}
        message={describeError(tApi, query.error)}
        onRetry={() => void query.refetch()}
      />
    );
  }
  if (loading) return <TableLoading label={t("hooks.loading")} />;
  return (
    <div className="flex flex-col gap-4">
      {visible.length === 0 ? (
        <ListEmptyState
          filtered={rows.length > 0}
          onClearFilters={onClearSearch}
          create={create}
          labels={{
            emptyTitle: t("hooks.emptyTitle"),
            emptyDescription: t("hooks.emptyDescription"),
            filteredTitle: t("hooks.filteredTitle"),
            filteredDescription: t("hooks.filteredDescription"),
            clearFilters: tList("clearFilters"),
          }}
        />
      ) : (
        <HookGuardrailsTable rows={visible} files={ready.files} />
      )}
      <ScriptList label={t("hooks.unusedScripts")} scripts={scriptsNoHookRuns(ready.files, rows)} />
    </div>
  );
}
