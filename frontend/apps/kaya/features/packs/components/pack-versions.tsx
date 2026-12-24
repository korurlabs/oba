"use client";

import Link from "next/link";
import { useState } from "react";
import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { InfoTip } from "@oba/ui/sky/info-tip";
import { LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { describeError } from "@/lib/api/error-text";
import { MemberLink, RelativeTime } from "@/components/common";
import { useNow } from "@/lib/use-now";

import { usePackVersions } from "../hooks/use-packs";
import { versionRows, type VersionRow } from "./pack-data";

/**
 * A pack's versions, newest first and paged, each opening its change, with
 * who proposed and who approved it. The answer does not say whether a person
 * is an agent, so each name links to their sessions.
 */
export function PackVersions({ packId }: { packId: string }) {
  const t = useTranslations("packs.versions");
  const tChanges = useTranslations("changes");
  const tApi = useTranslations("apiErrors");
  const now = useNow(60_000);
  const [page, setPage] = useState(1);
  const versions = usePackVersions(packId, page);
  const rows = versionRows(versions.data?.data ?? []);
  const pagination = versions.data?.pagination ?? null;

  return (
    <section className="flex flex-col gap-2">
      <div className="flex items-center gap-1.5">
        <h3 className="text-base font-semibold">{t("title")}</h3>
        <InfoTip label={t("helpLabel")}>{t("help")}</InfoTip>
      </div>
      {versions.error !== null && versions.data === undefined ? (
        <LoadError
          title={t("loadError")}
          message={describeError(tApi, versions.error)}
          onRetry={() => void versions.refetch()}
        />
      ) : versions.data === undefined ? (
        <TableLoading label={t("loading")} />
      ) : rows.length === 0 ? (
        <p className="text-muted-foreground text-sm">{t("none")}</p>
      ) : (
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>{t("version")}</TableHead>
              <TableHead>{t("status")}</TableHead>
              <TableHead>{t("created")}</TableHead>
              <TableHead>{t("by")}</TableHead>
              <TableHead>{t("approvedBy")}</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {rows.map((row: VersionRow) => (
              <TableRow key={row.id}>
                <TableCell className="font-medium">
                  <Link href={`/changes/${encodeURIComponent(row.id)}`} className="hover:underline">
                    #{row.number}
                  </Link>
                </TableCell>
                <TableCell>
                  <Badge variant={row.statusVariant}>{tChanges(`status.${row.status}`)}</Badge>
                </TableCell>
                <TableCell className="whitespace-nowrap">
                  <RelativeTime value={row.createdAt} now={now} />
                </TableCell>
                <TableCell className="whitespace-nowrap">
                  <MemberLink userId={row.proposedBy} name={row.proposedByName} />
                </TableCell>
                <TableCell className="whitespace-nowrap">
                  {row.approvedBy === null ? (
                    <span className="text-muted-foreground">{t("noApprover")}</span>
                  ) : (
                    <MemberLink userId={row.approvedBy} name={row.approvedByName} />
                  )}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}
      {pagination !== null && pagination.totalPages > 1 && (
        <nav aria-label={t("pages")} className="flex items-center justify-between gap-4 text-sm">
          <Button
            variant="outline"
            disabled={pagination.first}
            onClick={() => setPage(pagination.currentPage - 1)}
          >
            {t("newer")}
          </Button>
          <span className="text-muted-foreground">
            {t("page", {
              current: pagination.currentPage,
              total: pagination.totalPages,
              count: pagination.totalElements,
            })}
          </span>
          <Button
            variant="outline"
            disabled={pagination.last}
            onClick={() => setPage(pagination.currentPage + 1)}
          >
            {t("older")}
          </Button>
        </nav>
      )}
    </section>
  );
}
