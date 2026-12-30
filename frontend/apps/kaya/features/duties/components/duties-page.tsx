"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";
import { parseAsInteger, useQueryState } from "nuqs";

import { Button } from "@oba/ui/sky/button";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { EmptyState, TableLoading } from "@oba/ui/sky/page-states";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { UserLink } from "@/components/common";
import { ListPagination } from "@/components/common/list-parts";
import { useIdentity } from "@/lib/identity/identity-context";

import { DUTIES_PAGE_SIZE, useDuties } from "../hooks/use-duties";
import type { DutyListResponse } from "../schemas";
import { DutyLoadError, DutyStatusBadge, ReloadWarning, useDutyTimes } from "./duty-parts";

const COLUMNS = ["name", "status", "agent", "dailyTime", "namedUser"] as const;

function DutyRows({ duties }: { duties: readonly DutyListResponse[] }) {
  const t = useTranslations("duties");
  const timesOf = useDutyTimes();
  return (
    <Table>
      <TableHeader>
        <TableRow>
          {COLUMNS.map((column) => (
            <TableHead key={column}>{t(`fields.${column}`)}</TableHead>
          ))}
        </TableRow>
      </TableHeader>
      <TableBody>
        {duties.map((duty) => (
          <TableRow key={duty.id} className="align-top">
            <TableCell className="max-w-md min-w-40 font-medium break-words">
              <Link href={`/duties/${encodeURIComponent(duty.id)}`} className="hover:underline">
                {duty.name}
              </Link>
            </TableCell>
            <TableCell>
              <DutyStatusBadge status={duty.status} />
            </TableCell>
            <TableCell>
              <UserLink userId={duty.agent.id} name={duty.agent.name} agent />
            </TableCell>
            <TableCell className="whitespace-nowrap">{timesOf(duty.startTime).daily}</TableCell>
            <TableCell>
              <UserLink userId={duty.namedUser.id} name={duty.namedUser.name} />
            </TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}

/** The organization's standing duties: which agent does what, at which time of day. */
export function DutiesPage() {
  const t = useTranslations("duties");
  const tTitles = useTranslations("pages.titles");
  const { can } = useIdentity();
  const [urlPage, setPage] = useQueryState("page", parseAsInteger.withDefault(1));
  // The server refuses a page below 1, which a hand-written address can hold.
  const page = Math.max(1, urlPage);
  const { data, error, refetch } = useDuties({ page, amount: DUTIES_PAGE_SIZE });
  const rows = data?.data ?? [];
  // The page of the answer, not of the URL: while a new page loads, the previous answer
  // stays on screen, and an empty later page does not mean that there are no duties.
  const empty = (data?.pagination?.currentPage ?? page) > 1 ? "emptyPage" : "empty";
  // The server lets only an admin or owner create a duty.
  const newDuty = can("ADMIN") ? (
    <Button asChild>
      <Link href="/duties/new">{tTitles("newDuty")}</Link>
    </Button>
  ) : undefined;

  return (
    <div className="flex flex-col gap-6">
      <PageHeading title={t("title")} actions={newDuty} />
      {error && data && <ReloadWarning error={error} />}
      {error && !data ? (
        <DutyLoadError error={error} onRetry={() => void refetch()} />
      ) : !data ? (
        <TableLoading label={t("loading")} />
      ) : rows.length === 0 ? (
        <EmptyState
          title={t(`${empty}Title`)}
          description={t(`${empty}Description`)}
          action={empty === "empty" ? newDuty : undefined}
        />
      ) : (
        <DutyRows duties={rows} />
      )}
      <ListPagination
        pagination={data?.pagination}
        noun={t("pageNoun")}
        onPageChange={(next) => void setPage(next)}
      />
    </div>
  );
}
