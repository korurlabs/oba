"use client";

import { useMemo } from "react";
import { useLocale, useTranslations } from "next-intl";
import { ExternalLink, Pencil, Trash2 } from "lucide-react";
import type { ColumnDef } from "@tanstack/react-table";
import { formatDateOnly } from "@oba/shared/lib/date-only";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import { EvidenceType, type Evidence } from "../schemas";
import { controlSearchHref } from "../lib/compliance-routes";
import { NO_VALUE } from "../lib/display";

/** Where an evidence item's proof lives: a pull request, a ticket, a backup run or its files. */
function EvidenceSource({ evidence }: { evidence: Evidence }) {
  const t = useTranslations("compliance.evidence");
  const linkClass =
    "text-primary inline-flex items-center gap-1 text-xs underline-offset-2 hover:underline";

  switch (evidence.type) {
    case EvidenceType.PULL_REQUEST:
      if (!evidence.pullRequest) return <span className="text-muted-foreground">{NO_VALUE}</span>;
      return evidence.pullRequest.url ? (
        <a href={evidence.pullRequest.url} target="_blank" rel="noreferrer" className={linkClass}>
          <span className="truncate">{evidence.pullRequest.title}</span>
          <ExternalLink className="size-3 shrink-0" aria-hidden />
        </a>
      ) : (
        <span className="text-xs">{evidence.pullRequest.title}</span>
      );
    case EvidenceType.TICKET:
      if (!evidence.ticket) return <span className="text-muted-foreground">{NO_VALUE}</span>;
      return (
        <Link
          href={`/ticket/${encodeURIComponent(evidence.ticket.key)}`}
          className={linkClass}
          title={evidence.ticket.title}
        >
          <span className="font-mono">{evidence.ticket.key}</span>
        </Link>
      );
    case EvidenceType.BACKUP_RUN:
      return (
        <Link href="/backup-runs" className={linkClass}>
          {t("source.backupRun")}
        </Link>
      );
    case EvidenceType.FILE:
      return <span className="text-xs">{t("source.files")}</span>;
  }
}

export interface EvidenceColumnsOptions {
  canManage: boolean;
  today: string;
  onEdit: (evidence: Evidence) => void;
  onDelete: (evidence: Evidence) => void;
}

/** Columns of the evidence table; a sortable column's id is the server's `sortBy` value. */
export function useEvidenceColumns({ canManage, today, onEdit, onDelete }: EvidenceColumnsOptions) {
  const t = useTranslations("compliance.evidence");
  const locale = useLocale();

  return useMemo<ColumnDef<Evidence, unknown>[]>(() => {
    const columns: ColumnDef<Evidence, unknown>[] = [
      {
        id: "key",
        accessorKey: "key",
        header: t("columns.key"),
        size: 90,
        cell: ({ row }) => (
          <span className="font-mono text-xs font-semibold whitespace-nowrap">
            {row.original.key}
          </span>
        ),
      },
      {
        id: "title",
        accessorKey: "title",
        header: t("columns.title"),
        meta: { flex: true },
        cell: ({ row }) => (
          <span className="text-foreground text-sm font-medium">{row.original.title}</span>
        ),
      },
      {
        id: "type",
        accessorKey: "type",
        header: t("columns.type"),
        size: 130,
        cell: ({ row }) => (
          <span className="kazan-grid-chip">{t(`types.${row.original.type}`)}</span>
        ),
      },
      {
        id: "source",
        header: t("columns.source"),
        size: 180,
        enableSorting: false,
        cell: ({ row }) => <EvidenceSource evidence={row.original} />,
      },
      {
        id: "collectedAt",
        accessorKey: "collectedAt",
        header: t("columns.collectedAt"),
        size: 120,
        cell: ({ row }) => (
          <span className="text-xs tabular-nums">
            {formatDateOnly(row.original.collectedAt, locale)}
          </span>
        ),
      },
      {
        id: "validUntil",
        accessorKey: "validUntil",
        header: t("columns.validUntil"),
        size: 120,
        cell: ({ row }) => {
          const validUntil = row.original.validUntil;
          if (!validUntil) return <span className="text-muted-foreground">{NO_VALUE}</span>;
          const expired = validUntil < today;
          return (
            <span
              className={cn("text-xs tabular-nums", expired && "text-red-700 dark:text-red-400")}
              title={expired ? t("expired") : undefined}
            >
              {formatDateOnly(validUntil, locale)}
            </span>
          );
        },
      },
      {
        id: "controls",
        header: t("columns.controls"),
        size: 160,
        enableSorting: false,
        cell: ({ row }) =>
          row.original.controls.length === 0 ? (
            <span className="text-muted-foreground text-xs">{t("noControls")}</span>
          ) : (
            <ul className="flex flex-wrap gap-1">
              {row.original.controls.map((control) => (
                <li key={control.id}>
                  <Link
                    href={controlSearchHref(control.key)}
                    title={control.name}
                    className="text-primary font-mono text-xs underline-offset-2 hover:underline"
                  >
                    {control.key}
                  </Link>
                </li>
              ))}
            </ul>
          ),
      },
    ];
    if (canManage) {
      columns.push({
        id: "actions",
        header: () => <span className="sr-only">{t("columns.actions")}</span>,
        size: 90,
        enableSorting: false,
        cell: ({ row }) => (
          <div className="flex justify-end gap-1">
            <Button
              variant="ghost"
              size="icon"
              aria-label={t("editTitle", { key: row.original.key })}
              onClick={() => onEdit(row.original)}
            >
              <Pencil className="size-4" aria-hidden />
            </Button>
            <Button
              variant="ghost"
              size="icon"
              aria-label={t("deleteTitle", { key: row.original.key })}
              onClick={() => onDelete(row.original)}
            >
              <Trash2 className="size-4" aria-hidden />
            </Button>
          </div>
        ),
      });
    }
    return columns;
  }, [t, locale, canManage, today, onEdit, onDelete]);
}
