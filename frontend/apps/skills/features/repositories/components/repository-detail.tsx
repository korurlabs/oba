"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";
import type { ReactNode } from "react";

import { Badge } from "@oba/ui/sky/badge";
import {
  Card,
  CardAction,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@oba/ui/sky/card";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { EmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { MachineLink, PackLink, RelativeTime, SessionLink, UserLink } from "@/components/common";
import { useLessons } from "@/features/lessons/hooks/use-lessons";
import type { LessonListResponse } from "@/features/lessons/schemas";
import { planUserIsAgent } from "@/features/plans/components/plan-data";
import { PlanReviewBadge } from "@/features/plans/components/plan-review-badge";
import { usePlans } from "@/features/plans/hooks/use-plans";
import type { PlanListResponse } from "@/features/plans/schemas";
import { ReleaseRows } from "@/features/releases/components/repository-releases";
import { useReleases } from "@/features/releases/hooks/use-releases";
import { releaseHref } from "@/features/scope/components/scope-data";
import type { RepositoryPackEntryResponse } from "@/features/scope/schemas";
import { useSessions } from "@/features/sessions/hooks/use-sessions";
import type { SessionListResponse } from "@/features/sessions/schemas";
import { ERROR_CODES, SkillsApiError } from "@/lib/api/errors";
import { describeError } from "@/lib/api/error-text";
import { useIdentity } from "@/lib/identity/identity-context";
import { useNow } from "@/lib/use-now";

import { useRepository } from "../hooks/use-repositories";
import { useRepositoryPackChoice } from "../hooks/use-repository-packs";
import type { RepositoryListResponse } from "../schemas";
import { EditRepositoryDialog } from "./repositories-page";
import { REPOSITORY_PAGE_ROWS, repositoryListHrefs } from "./repository-detail-data";
import { RepositoryPacksDialog } from "./repository-packs-dialog";

/** Ages on the page move once a minute, finer than any of them is shown. */
const AGE_TICK_MS = 60_000;

function Row({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="grid grid-cols-1 gap-1 py-2 sm:grid-cols-[12rem_1fr] sm:gap-4">
      <dt className="text-muted-foreground text-sm">{label}</dt>
      <dd className="min-w-0 text-sm break-words">{children}</dd>
    </div>
  );
}

function AllLink({ href, children }: { href: string; children: ReactNode }) {
  return (
    <Link href={href} className="text-primary text-xs font-medium hover:underline">
      {children}
    </Link>
  );
}

/** One section of the page: a card whose body loads, fails and empties on its own. */
function Section({
  title,
  description,
  action,
  children,
}: {
  title: string;
  description?: ReactNode;
  action?: ReactNode;
  children: ReactNode;
}) {
  return (
    <Card>
      <CardHeader>
        <CardTitle>{title}</CardTitle>
        {description !== undefined && <CardDescription>{description}</CardDescription>}
        {action !== undefined && <CardAction>{action}</CardAction>}
      </CardHeader>
      <CardContent>{children}</CardContent>
    </Card>
  );
}

function NoRows({ children }: { children: ReactNode }) {
  return <p className="text-muted-foreground text-sm">{children}</p>;
}

function OverviewCard({ repository, now }: { repository: RepositoryListResponse; now: number }) {
  const t = useTranslations("repositories");
  return (
    <Section title={t("detail.overview")}>
      <dl className="divide-y">
        <Row label={t("fields.remote")}>
          <span className="font-mono text-xs break-all">{repository.remoteUrl}</span>
        </Row>
        <Row label={t("fields.status")}>
          <Badge variant={repository.status === "ACTIVE" ? "success" : "muted"}>
            {t(`statuses.${repository.status}`)}
          </Badge>
        </Row>
        <Row label={t("fields.ticketUrlTemplate")}>
          {repository.ticketUrlTemplate ? (
            <span className="font-mono text-xs break-all">{repository.ticketUrlTemplate}</span>
          ) : (
            <span className="text-muted-foreground">{t("page.noTemplate")}</span>
          )}
        </Row>
        <Row label={t("detail.connected")}>
          <RelativeTime value={repository.createdAt} now={now} />
        </Row>
        <Row label={t("detail.lastChanged")}>
          <RelativeTime value={repository.updatedAt} now={now} fallback="-" />
        </Row>
      </dl>
    </Section>
  );
}

/** The packs the repository receives, where each lands, and the release that delivers them. */
function DeliveredConfig({ repositoryId }: { repositoryId: string }) {
  const t = useTranslations("repositories");
  const tApi = useTranslations("apiErrors");
  const { list } = useRepositoryPackChoice(repositoryId, true);
  const data = list.data?.data ?? null;
  let body: ReactNode;
  if (list.error !== null && data === null) {
    body = (
      <LoadError
        title={t("detail.packsLoadFailed")}
        message={describeError(tApi, list.error)}
        onRetry={() => void list.refetch()}
      />
    );
  } else if (data === null) {
    body = <TableLoading label={t("detail.packsLoading")} />;
  } else {
    body = (
      <dl className="divide-y">
        <Row label={t("detail.latestRelease")}>
          {data.release ? (
            <Link href={releaseHref(repositoryId, data.release.number)} className="hover:underline">
              {t("detail.releaseNumber", { number: data.release.number })}
            </Link>
          ) : (
            <span className="text-muted-foreground">{t("detail.noRelease")}</span>
          )}
        </Row>
        <Row label={t("connect.packs")}>
          {data.packs.length === 0 ? (
            <span className="text-muted-foreground">{t("detail.noPacks")}</span>
          ) : (
            <ul className="flex flex-col gap-1">
              {data.packs.map((pack: RepositoryPackEntryResponse) => (
                <li key={pack.id} className="flex flex-wrap items-center gap-2">
                  <PackLink packId={pack.id} name={pack.name} className="font-medium" />
                  {pack.required && <Badge variant="muted">{t("packs.everyRepository")}</Badge>}
                  <span className="text-muted-foreground font-mono text-xs">
                    {pack.rootPath || t("detail.rootFolder")}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </Row>
      </dl>
    );
  }
  return (
    <Section
      title={t("detail.packsTitle")}
      description={t("detail.packsDescription")}
      action={
        <AllLink href={repositoryListHrefs(repositoryId).files}>{t("detail.browseFiles")}</AllLink>
      }
    >
      {body}
    </Section>
  );
}

function ReleaseHistory({ repositoryId }: { repositoryId: string }) {
  const t = useTranslations("repositories.detail");
  const tApi = useTranslations("apiErrors");
  const releases = useReleases(repositoryId, 1, REPOSITORY_PAGE_ROWS.releases);
  const rows = releases.data?.data ?? null;
  let body: ReactNode;
  if (releases.error !== null && rows === null) {
    body = (
      <LoadError
        title={t("releasesLoadFailed")}
        message={describeError(tApi, releases.error)}
        onRetry={() => void releases.refetch()}
      />
    );
  } else if (rows === null) {
    body = <TableLoading label={t("releasesLoading")} />;
  } else if (rows.length === 0) {
    body = <NoRows>{t("noRelease")}</NoRows>;
  } else {
    body = <ReleaseRows repositoryId={repositoryId} releases={rows} />;
  }
  return (
    <Section
      title={t("releasesTitle")}
      action={
        <AllLink href={repositoryListHrefs(repositoryId).releases}>{t("allReleases")}</AllLink>
      }
    >
      {body}
    </Section>
  );
}

/**
 * The newest sessions in the repository. Below ADMIN the server lists only
 * the viewer's own sessions and those of their agents, so the title says so.
 */
function RecentSessions({ repositoryId, now }: { repositoryId: string; now: number }) {
  const t = useTranslations("repositories.detail");
  const tApi = useTranslations("apiErrors");
  const { can } = useIdentity();
  const sessions = useSessions({ repositoryId, page: 1, amount: REPOSITORY_PAGE_ROWS.sessions });
  const rows = sessions.data?.data ?? null;
  const total = sessions.data?.pagination?.totalElements;
  let body: ReactNode;
  if (sessions.error !== null && rows === null) {
    body = (
      <LoadError
        title={t("sessionsLoadFailed")}
        message={describeError(tApi, sessions.error)}
        onRetry={() => void sessions.refetch()}
      />
    );
  } else if (rows === null) {
    body = <TableLoading label={t("sessionsLoading")} />;
  } else if (rows.length === 0) {
    body = <NoRows>{t("noSessions")}</NoRows>;
  } else {
    body = (
      <Table>
        <TableHeader>
          <TableRow>
            <TableHead>{t("session")}</TableHead>
            <TableHead>{t("user")}</TableHead>
            <TableHead>{t("machine")}</TableHead>
            <TableHead>{t("lastActivity")}</TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {rows.map((session: SessionListResponse) => (
            <TableRow key={session.id}>
              <TableCell className="max-w-72">
                <SessionLink
                  sessionId={session.sessionId}
                  title={session.title}
                  startedAt={session.startedAt}
                  className="block truncate"
                />
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <UserLink
                  userId={session.userId}
                  name={session.userDisplayName}
                  agent={session.userKind === "AGENT"}
                />
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <MachineLink machineId={session.machineId} name={session.machineName} />
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <RelativeTime value={session.lastEventAt ?? session.startedAt} now={now} />
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    );
  }
  return (
    <Section
      title={t(can("ADMIN") ? "sessionsTitle" : "ownSessionsTitle")}
      description={total === undefined ? undefined : t("sessionCount", { count: total })}
      action={
        <AllLink href={repositoryListHrefs(repositoryId).sessions}>{t("allSessions")}</AllLink>
      }
    >
      {body}
    </Section>
  );
}

function RepositoryPlans({ repositoryId, now }: { repositoryId: string; now: number }) {
  const t = useTranslations("repositories.detail");
  const tPlans = useTranslations("plans");
  const tApi = useTranslations("apiErrors");
  const plans = usePlans({ repositoryId, page: 1, amount: REPOSITORY_PAGE_ROWS.plans });
  const rows = plans.data?.data ?? null;
  const total = plans.data?.pagination?.totalElements;
  let body: ReactNode;
  if (plans.error !== null && rows === null) {
    body = (
      <LoadError
        title={t("plansLoadFailed")}
        message={describeError(tApi, plans.error)}
        onRetry={() => void plans.refetch()}
      />
    );
  } else if (rows === null) {
    body = <TableLoading label={t("plansLoading")} />;
  } else if (rows.length === 0) {
    body = <NoRows>{t("noPlans")}</NoRows>;
  } else {
    body = (
      <ul className="divide-y">
        {rows.map((plan: PlanListResponse) => (
          <li key={plan.id} className="flex flex-col gap-1 py-2 text-sm">
            <div className="flex items-center justify-between gap-2">
              <Link
                href={`/plans/${encodeURIComponent(plan.id)}`}
                className="truncate font-medium hover:underline"
              >
                {plan.title}
              </Link>
              <PlanReviewBadge state={plan.reviewState} />
            </div>
            <span className="text-muted-foreground flex flex-wrap gap-x-2 text-xs">
              <span>{tPlans(`kind.${plan.kind}`)}</span>
              <UserLink userId={plan.user.id} name={plan.user.name} agent={planUserIsAgent(plan)} />
              <RelativeTime value={plan.lastChangedAt} now={now} />
            </span>
          </li>
        ))}
      </ul>
    );
  }
  return (
    <Section
      title={t("plansTitle")}
      description={total === undefined ? undefined : t("planCount", { count: total })}
      action={<AllLink href={repositoryListHrefs(repositoryId).plans}>{t("allPlans")}</AllLink>}
    >
      {body}
    </Section>
  );
}

function RepositoryLessons({ repositoryId, now }: { repositoryId: string; now: number }) {
  const t = useTranslations("repositories.detail");
  const tApi = useTranslations("apiErrors");
  const lessons = useLessons({
    repositoryId,
    status: "APPROVED",
    page: 1,
    amount: REPOSITORY_PAGE_ROWS.lessons,
  });
  const rows = lessons.data?.data ?? null;
  const total = lessons.data?.pagination?.totalElements;
  let body: ReactNode;
  if (lessons.error !== null && rows === null) {
    body = (
      <LoadError
        title={t("lessonsLoadFailed")}
        message={describeError(tApi, lessons.error)}
        onRetry={() => void lessons.refetch()}
      />
    );
  } else if (rows === null) {
    body = <TableLoading label={t("lessonsLoading")} />;
  } else if (rows.length === 0) {
    body = <NoRows>{t("noLessons")}</NoRows>;
  } else {
    body = (
      <ul className="divide-y">
        {rows.map((lesson: LessonListResponse) => (
          <li key={lesson.id} className="flex flex-col gap-1 py-2 text-sm">
            <Link
              href={`/lessons/${encodeURIComponent(lesson.id)}`}
              className="truncate font-medium hover:underline"
            >
              {lesson.title}
            </Link>
            <span className="text-muted-foreground flex flex-wrap gap-x-2 text-xs">
              <UserLink
                userId={lesson.user.id}
                name={lesson.user.name}
                agent={lesson.user.userKind === "AGENT"}
              />
              <RelativeTime value={lesson.updatedAt} now={now} />
            </span>
          </li>
        ))}
      </ul>
    );
  }
  return (
    <Section
      title={t("lessonsTitle")}
      description={total === undefined ? undefined : t("lessonCount", { count: total })}
      action={<AllLink href={repositoryListHrefs(repositoryId).lessons}>{t("allLessons")}</AllLink>}
    >
      {body}
    </Section>
  );
}

/**
 * One repository: what Skills delivers to it and the release history, the
 * sessions recorded in it, and the plans and lessons written for it. Each
 * section loads on its own, so one failing read leaves the others readable.
 */
export function RepositoryDetail({ repositoryId }: { repositoryId: string }) {
  const t = useTranslations("repositories");
  const tApi = useTranslations("apiErrors");
  const { can } = useIdentity();
  const read = useRepository(repositoryId);
  const now = useNow(AGE_TICK_MS);
  const repository = read.data?.data ?? null;

  if (read.error !== null && repository === null) {
    if (
      read.error instanceof SkillsApiError &&
      read.error.status === 404 &&
      read.error.code === ERROR_CODES.NOT_FOUND
    ) {
      return (
        <EmptyState
          title={t("detail.notFoundTitle")}
          description={t("detail.notFoundDescription")}
        />
      );
    }
    return (
      <LoadError
        title={t("detail.loadFailed")}
        message={describeError(tApi, read.error)}
        onRetry={() => void read.refetch()}
      />
    );
  }
  if (repository === null) return <TableLoading label={t("detail.loading")} />;

  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={repository.name}
        back={{ href: "/repositories", label: t("page.title") }}
        description={<span className="font-mono text-xs">{repository.remoteUrl}</span>}
        actions={
          <div className="flex items-center gap-1">
            {can("ADMIN") && <EditRepositoryDialog repository={repository} />}
            {can("OWNER") && (
              <RepositoryPacksDialog
                repositoryId={repository.id}
                repositoryName={repository.name}
              />
            )}
          </div>
        }
      />
      <div className="grid gap-6 lg:grid-cols-2">
        <OverviewCard repository={repository} now={now} />
        <DeliveredConfig repositoryId={repository.id} />
      </div>
      <RecentSessions repositoryId={repository.id} now={now} />
      <div className="grid gap-6 lg:grid-cols-2">
        <RepositoryPlans repositoryId={repository.id} now={now} />
        <RepositoryLessons repositoryId={repository.id} now={now} />
      </div>
      <ReleaseHistory repositoryId={repository.id} />
    </div>
  );
}
