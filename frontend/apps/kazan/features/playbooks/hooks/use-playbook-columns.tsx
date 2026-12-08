"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { playbookDetailHref } from "../lib/playbook-routes";
import type { PlaybookListItem } from "../schemas";

/**
 * Columns of the playbook table. A column's id is the server's `sortBy`
 * value, so a header click sorts on the server; the step count has no server
 * sort and is not sortable. The key and the title link to the playbook's
 * page. The title takes the free width; every other column has a fixed width
 * so the rows line up.
 */
export function usePlaybookColumns() {
  const t = useTranslations("playbooks");
  const dates = useDateFormat();

  return useMemo<ColumnDef<PlaybookListItem, unknown>[]>(
    () => [
      {
        id: "key",
        accessorKey: "key",
        header: t("columns.key"),
        size: 110,
        cell: ({ row }) => (
          <Link
            href={playbookDetailHref(row.original.id)}
            className="text-foreground font-mono text-xs font-semibold tracking-[0.08em] whitespace-nowrap underline-offset-2 hover:underline"
          >
            {row.original.key}
          </Link>
        ),
      },
      {
        id: "title",
        accessorKey: "title",
        header: t("columns.title"),
        meta: { flex: true },
        cell: ({ row }) => (
          <Link
            href={playbookDetailHref(row.original.id)}
            className="text-foreground block truncate text-sm font-medium underline-offset-2 hover:underline"
          >
            {row.original.title}
          </Link>
        ),
      },
      {
        id: "stepCount",
        accessorKey: "stepCount",
        header: t("columns.steps"),
        size: 96,
        enableSorting: false,
        cell: ({ row }) => (
          <span className="text-muted-foreground font-mono text-xs tabular-nums">
            {t("stepCount", { count: row.original.stepCount })}
          </span>
        ),
      },
      {
        id: "updatedAt",
        accessorKey: "updatedAt",
        header: t("columns.updatedAt"),
        size: 112,
        cell: ({ row }) => (
          <span className="text-muted-foreground font-mono text-xs whitespace-nowrap tabular-nums">
            {dates.formatDate(row.original.updatedAt)}
          </span>
        ),
      },
    ],
    [t, dates]
  );
}
