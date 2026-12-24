"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useTranslations } from "next-intl";
import type { MouseEvent } from "react";

import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import type { ReadyScope } from "@/features/scope/components";
import { effectiveOf } from "@/features/scope/components/effective-items";
import { ItemPack } from "@/features/scope/components/item-pack";
import { useConfirmLeave, useGuardedLink } from "@/features/versions/components/draft-context";
import { OriginBadge } from "@/features/versions/components/file-viewer";
import { ItemStatusBadges } from "@/features/versions/components/override-status";

import { ruleDetailHref } from "./rule-links";
import { ROW_FIELDS, rowField, type FileListTab, type RuleTabRow } from "./rule-rows";

export type RulesTableProps = {
  tab: FileListTab;
  /** The tab's files in list order, each with what its kind list says about it. */
  rows: readonly RuleTabRow[];
  ready: ReadyScope;
  /** A row's detail page; the tab's Rules detail page when absent. */
  detailHref?: (path: string, current: URLSearchParams) => string;
};

/** A tab's files as a full-width table; a row opens the file's detail page. */
export function RulesTable({ tab, rows, ready, detailHref }: RulesTableProps) {
  const t = useTranslations("rules");
  const tScope = useTranslations("scope");
  const router = useRouter();
  const searchParams = useSearchParams();
  const guard = useGuardedLink();
  const confirmLeave = useConfirmLeave();
  const current = new URLSearchParams(searchParams.toString());

  return (
    <Table aria-label={t("table.label")}>
      <TableHeader>
        <TableRow>
          <TableHead>{t("table.path")}</TableHead>
          <TableHead>{t("table.title")}</TableHead>
          <TableHead>{t(`table.${ROW_FIELDS[tab]}`)}</TableHead>
          <TableHead>{t("table.from")}</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {rows.map((row: RuleTabRow) => {
          const { file, summary } = row;
          const href = detailHref
            ? detailHref(file.path, current)
            : ruleDetailHref(tab, file.path, current);
          const origin = ready.origins.get(file.path);
          const field = rowField(t, tScope, tab, row);
          return (
            <TableRow
              key={file.path}
              className="cursor-pointer align-top"
              onClick={(event: MouseEvent<HTMLTableRowElement>) => {
                // The path link navigates by itself; the rest of the row follows it.
                if ((event.target as HTMLElement).closest("a")) return;
                if (confirmLeave()) router.push(href);
              }}
            >
              <TableCell className="max-w-md whitespace-normal">
                <div className="flex flex-col items-start gap-1">
                  <Link
                    href={href}
                    onClick={guard}
                    className="font-mono text-xs break-all hover:underline"
                  >
                    {file.path}
                  </Link>
                  {origin && <OriginBadge origin={origin} />}
                  <ItemStatusBadges
                    item={effectiveOf(ready.effective, file.path)}
                    owners={ready.owners}
                  />
                </div>
              </TableCell>
              <TableCell className="max-w-sm break-words whitespace-normal">
                {summary?.title ?? null}
              </TableCell>
              <TableCell className="text-muted-foreground max-w-sm break-words whitespace-normal">
                {field}
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <ItemPack ownerId={file.ownerId} scope={ready.scope} owners={ready.owners} />
              </TableCell>
            </TableRow>
          );
        })}
      </TableBody>
    </Table>
  );
}
