"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";

import { Button } from "@oba/ui/sky/button";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { TableLoading } from "@oba/ui/sky/page-states";
import { RepositoryLink } from "@/components/common";
import { showHiddenCharacters } from "@/components/common/markdown-blocks";
import { useIdentity } from "@/lib/identity/identity-context";

import { useDuty } from "../hooks/use-duties";
import type { DutyDetailResponse } from "../schemas";
import { DutyActions } from "./duty-actions";
import { DutyJournal } from "./duty-journal";
import { DutyLoadError, DutyStatusBadge, ReloadWarning, useDutyTimes } from "./duty-parts";

function DutyFacts({ duty }: { duty: DutyDetailResponse }) {
  const t = useTranslations("duties");
  const timesOf = useDutyTimes();
  const { id, name } = duty.repository;
  const facts = [
    ["status", <DutyStatusBadge key="status" status={duty.status} />],
    ["repository", <RepositoryLink key="repository" repositoryId={id} name={name} />],
    ["workflow", duty.workflowName],
    ["dailyTime", timesOf(duty.startTime).daily],
    ["runsPerDay", duty.maxRunsPerDay],
    ["ticketStartsPerWeek", duty.maxTicketStartsPerWeek],
  ] as const;
  return (
    <dl className="grid grid-cols-2 gap-x-6 gap-y-2 sm:grid-cols-3">
      {facts.map(([field, value]) => (
        <div key={field} className="flex min-w-0 flex-col gap-0.5">
          <dt className="text-muted-foreground text-xs">{t(`fields.${field}`)}</dt>
          <dd className="text-sm break-words">{value}</dd>
        </div>
      ))}
    </dl>
  );
}

/** One duty: what its agent works towards, within which limits, whether it is on, and its journal. */
export function DutyDetail({ dutyId }: { dutyId: string }) {
  const t = useTranslations("duties");
  const tTitles = useTranslations("pages.titles");
  const { can } = useIdentity();
  const { data, error, refetch } = useDuty(dutyId);
  const duty = data?.data;
  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={duty?.name ?? tTitles("duty")}
        back={{ href: "/duties", label: t("all") }}
        actions={
          duty && (
            <>
              {can("ADMIN") && (
                <Button asChild variant="outline">
                  <Link href={`/duties/${encodeURIComponent(duty.id)}/edit`}>
                    {tTitles("editDuty")}
                  </Link>
                </Button>
              )}
              <DutyActions duty={duty} />
            </>
          )
        }
      />
      {error && duty && <ReloadWarning error={error} />}
      {duty ? (
        <>
          <DutyFacts duty={duty} />
          <section className="flex flex-col gap-2" aria-labelledby="duty-goal-title">
            <h2 id="duty-goal-title">{t("fields.goal")}</h2>
            {/* Raw text, not markdown: whoever starts the duty approves every character of it. */}
            <pre className="bg-muted rounded-md p-3 font-mono text-sm break-words whitespace-pre-wrap">
              {showHiddenCharacters(duty.goal)}
            </pre>
          </section>
          <DutyJournal dutyId={duty.id} />
        </>
      ) : error ? (
        <DutyLoadError error={error} onRetry={() => void refetch()} />
      ) : (
        <TableLoading label={t("loading")} />
      )}
    </div>
  );
}
