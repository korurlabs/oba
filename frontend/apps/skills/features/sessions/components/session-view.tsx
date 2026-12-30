"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useMemo, useState, type FormEvent, type ReactNode } from "react";
import { AlertTriangle, GitPullRequest, Plus, Ticket, Trash2, X } from "lucide-react";
import { useTranslations } from "next-intl";

import {
  AccountLink,
  MachineLink,
  RelativeTime,
  RepositoryLink,
  UserLink,
} from "@/components/common";
import { Markdown } from "@/components/common/markdown";
import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@oba/ui/sky/card";
import { ConfirmDialog } from "@/components/ui/confirm-dialog";
import { Field, Input, NativeSelect } from "@oba/ui/sky/field";
import {
  linkText,
  sessionState,
  sessionTitle,
  type SessionsTranslator,
} from "@/features/sessions/components/wall-data";
import { SessionLessonsPanel } from "@/features/lessons/components/session-lessons-panel";
import { SessionPlansPanel } from "@/features/plans/components/session-plans-panel";
import { SessionLinkKind, type SessionLinkResponse } from "@/features/sessions/schemas";
import { describeError, errorMessage } from "@/lib/api/error-text";
import { accountPlanText, type ClaudePlanTranslator } from "@/lib/claude-plan";
import { useIdentity } from "@/lib/identity/identity-context";
import { useNow } from "@/lib/use-now";

import {
  isSessionNotFound,
  mayDeleteSession,
  useAddSessionLink,
  useSessionDetail,
  useDeleteSession,
  useRemoveSessionLink,
} from "../hooks/use-session-detail";
import {
  createSessionLinkCreateRequestSchema,
  type HandoffStatusValue,
  type SessionDetailResponse,
  type SessionHandoffResponse,
} from "../schemas";
import { buildSession, type LoadedHandoff, type SessionData } from "./session-data";
import { ConfigReleaseBadge } from "./config-release-badge";
import { SessionStateBadge } from "./session-state-badge";
import { Timeline } from "./timeline";
import { buildTimeline } from "./timeline-data";
import { WaitingBanner } from "./waiting-banner";

export type SessionViewProps = {
  sessionId: string;
};

const NO_HANDOFFS: readonly SessionHandoffResponse[] = [];

/**
 * One session: whether it waits for the user, its plans, its handoffs, its
 * lessons and its timeline. It reloads when the live stream reports a change
 * of the session.
 */
export function SessionView({ sessionId }: SessionViewProps) {
  const t = useTranslations("sessions.view");
  const tApi = useTranslations("apiErrors");
  const tEvents = useTranslations("events");
  const { detail, events, handoffs, deleted } = useSessionDetail(sessionId);
  const sessionDetail = detail.data?.data ?? null;
  const records = events.data?.data ?? null;
  const snapshots = handoffs.data?.data ?? (handoffs.error === null ? null : NO_HANDOFFS);

  const session = useMemo(
    () =>
      sessionDetail === null || records === null || snapshots === null
        ? null
        : buildSession(tEvents, sessionDetail, records, snapshots),
    [tEvents, sessionDetail, records, snapshots]
  );

  if (deleted) {
    return <SessionDeleted />;
  }
  if (isSessionNotFound(detail.error)) {
    return <SessionNotFound sessionId={sessionId} />;
  }
  const firstError = sessionDetail === null ? detail.error : records === null ? events.error : null;
  if (firstError !== null) {
    return (
      <SessionError
        message={errorMessage(tApi, firstError)}
        onRetry={() => {
          void detail.refetch();
          void events.refetch();
        }}
      />
    );
  }
  if (session === null) {
    return <SessionLoading />;
  }

  const warnings = [
    detail.error === null ? null : t("reloadFailed", { reason: errorMessage(tApi, detail.error) }),
    events.error === null ? null : t("eventsFailed", { reason: errorMessage(tApi, events.error) }),
    handoffs.error === null
      ? null
      : t("handoffsFailed", { reason: errorMessage(tApi, handoffs.error) }),
    session.problems.length > 0
      ? t("unreadable", {
          count: session.problems.length,
          line: String(session.problems[0]?.line),
          reason: String(session.problems[0]?.reason),
        })
      : null,
  ].filter((text): text is string => text !== null);

  return <SessionPage session={session} warnings={warnings} />;
}

function LinkBadge({ link }: { link: SessionLinkResponse }) {
  const Icon = link.kind === "PULL_REQUEST" ? GitPullRequest : Ticket;
  const text = linkText(link);
  const badge = (
    <Badge variant="outline" className="font-mono">
      <Icon className="size-3" aria-hidden />
      {text}
    </Badge>
  );
  return link.url ? (
    <a href={link.url} target="_blank" rel="noreferrer">
      {badge}
    </a>
  ) : (
    badge
  );
}

type SessionFact = {
  label: string;
  value: ReactNode;
  /** The whole value on hover, for a text a narrow column cuts short. */
  title?: string;
};

/**
 * The facts a session header lists: who ran it, where, when, on which Claude
 * account and plan, and with which Claude Code and model. A fact the recorder
 * did not capture reads as unknown.
 */
function facts(
  t: SessionsTranslator,
  tPlan: ClaudePlanTranslator,
  detail: SessionDetailResponse,
  now: number
): SessionFact[] {
  const unknown = t("view.facts.unknown");
  const plan = accountPlanText(tPlan, detail) ?? unknown;
  return [
    {
      label: t("view.facts.user"),
      value: (
        <UserLink
          userId={detail.userId}
          name={detail.userDisplayName}
          agent={detail.userKind === "AGENT"}
        />
      ),
    },
    {
      label: t("view.facts.machine"),
      value: <MachineLink machineId={detail.machineId} name={detail.machineName} />,
    },
    {
      label: t("view.facts.started"),
      value: <RelativeTime value={detail.startedAt} now={now} fallback={unknown} />,
    },
    {
      label: t("view.facts.account"),
      value: detail.accountEmail ? (
        <AccountLink accountId={detail.accountId} label={detail.accountEmail} />
      ) : (
        unknown
      ),
      title: detail.accountEmail ?? undefined,
    },
    { label: t("view.facts.subscription"), value: plan, title: plan },
    {
      label: t("view.facts.claudeCode"),
      value: detail.claudeCodeVersion ?? unknown,
    },
    { label: t("view.facts.model"), value: detail.model ?? unknown },
  ];
}

/**
 * Why a session is flagged: it reported a git email that another member
 * holds, so someone may have run it under another person's identity.
 */
function IdentityWarning({ detail }: { detail: SessionDetailResponse }) {
  const t = useTranslations("sessions.identity");
  if (!detail.identityConflictUserDisplayName) return null;
  const user = () => (
    <UserLink
      userId={detail.identityConflictUserId}
      name={detail.identityConflictUserDisplayName}
      agent={detail.identityConflictUserKind === "AGENT"}
      className="font-medium"
    />
  );
  return (
    <p className="text-warning-text flex items-start gap-2 text-sm" role="status">
      <AlertTriangle className="mt-0.5 size-4 shrink-0" aria-hidden />
      <span>
        {detail.gitAuthorEmail
          ? t.rich("detail", { email: detail.gitAuthorEmail, user })
          : t.rich("detailNoEmail", { user })}
      </span>
    </p>
  );
}

function AddSessionLink({ sessionId }: { sessionId: string }) {
  const t = useTranslations("sessions.links");
  const tValidation = useTranslations("sessions.links.validation");
  const tApi = useTranslations("apiErrors");
  const schema = useMemo(() => createSessionLinkCreateRequestSchema(tValidation), [tValidation]);
  const add = useAddSessionLink();
  const [kind, setKind] = useState<SessionLinkKind>(SessionLinkKind.KAZAN_TICKET);
  const [reference, setReference] = useState("");
  const [error, setError] = useState<string | null>(null);
  const submit = (event: FormEvent) => {
    event.preventDefault();
    const parsed = schema.safeParse({ kind, reference });
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message ?? t("checkInput"));
      return;
    }
    setError(null);
    add.mutate(
      { sessionId, data: parsed.data },
      {
        onSuccess: () => setReference(""),
        onError: (failure: unknown) => setError(describeError(tApi, failure)),
      }
    );
  };
  return (
    <form onSubmit={submit} className="flex flex-wrap items-end gap-2">
      <Field label={t("kindLabel")} className={error ? "mb-5" : undefined}>
        <NativeSelect
          value={kind}
          onChange={(event) => setKind(event.target.value as SessionLinkKind)}
        >
          {Object.values(SessionLinkKind).map((value: SessionLinkKind) => (
            <option key={value} value={value}>
              {t(`kind.${value}`)}
            </option>
          ))}
        </NativeSelect>
      </Field>
      <Field label={t("addLabel")} error={error} className="min-w-64 flex-1">
        <Input
          value={reference}
          maxLength={500}
          placeholder={
            kind === SessionLinkKind.KAZAN_TICKET
              ? "SKILLS-42"
              : "https://github.com/owner/repo/pull/42"
          }
          onChange={(event) => setReference(event.target.value)}
        />
      </Field>
      <Button
        type="submit"
        variant="outline"
        disabled={add.isPending}
        className={error ? "mb-5" : undefined}
      >
        <Plus aria-hidden />
        {t("add")}
      </Button>
    </form>
  );
}

/**
 * The session's pull requests and Kazan tickets. Every member may add or remove
 * one; a link the recorder found comes back when a later batch names it again.
 */
export function SessionLinks({ detail }: { detail: SessionDetailResponse }) {
  const t = useTranslations("sessions.links");
  const remove = useRemoveSessionLink();
  return (
    <section className="flex flex-col gap-2" aria-label={t("label")}>
      {detail.links.length === 0 ? (
        <p className="text-muted-foreground text-sm">{t("empty")}</p>
      ) : (
        <ul className="flex flex-wrap items-center gap-1.5">
          {detail.links.map((link: SessionLinkResponse) => (
            <li key={link.id} className="inline-flex items-center gap-0.5">
              <LinkBadge link={link} />
              <ConfirmDialog
                trigger={
                  <Button
                    variant="ghost"
                    size="icon-xs"
                    aria-label={t("remove", { link: linkText(link) })}
                  >
                    <X aria-hidden />
                  </Button>
                }
                title={t("remove", { link: linkText(link) })}
                // What removing a link does depends on who added it.
                description={t(`removal.${link.source}`)}
                confirmLabel={t("removeConfirm")}
                destructive
                onConfirm={() =>
                  remove.mutateAsync({ sessionId: detail.sessionId, linkId: link.id })
                }
              />
            </li>
          ))}
        </ul>
      )}
      <AddSessionLink sessionId={detail.sessionId} />
    </section>
  );
}

/** Deletes the whole session after a confirmation, then goes back to the wall; for its user or an admin. */
export function DeleteSession({ detail }: { detail: SessionDetailResponse }) {
  const t = useTranslations("sessions.delete");
  const identity = useIdentity();
  const router = useRouter();
  const remove = useDeleteSession();
  if (!mayDeleteSession(identity, detail)) return null;
  return (
    <ConfirmDialog
      trigger={
        <Button variant="outline" size="sm">
          <Trash2 aria-hidden />
          {t("button")}
        </Button>
      }
      title={t("title")}
      description={t("description")}
      confirmLabel={t("confirm")}
      destructive
      onConfirm={async () => {
        await remove.mutateAsync(detail.sessionId);
        router.push("/");
      }}
    />
  );
}

const HANDOFF_VARIANTS: Readonly<Record<HandoffStatusValue, "success" | "warning" | "error">> = {
  DONE: "success",
  PARTIAL: "warning",
  BLOCKED: "error",
};

/** Every handoff the session wrote, with its status and its latest snapshot rendered. */
function SessionHandoffs({ handoffs }: { handoffs: ReadonlyMap<string, LoadedHandoff> }) {
  const t = useTranslations("sessions.view");
  if (handoffs.size === 0) {
    return <p className="text-muted-foreground text-sm">{t("handoffsEmpty")}</p>;
  }
  return (
    <ul className="flex flex-col gap-2">
      {[...handoffs.entries()].map(([path, loaded]: [string, LoadedHandoff]) => (
        <li key={path} className="rounded-lg border">
          <details>
            <summary className="flex cursor-pointer flex-wrap items-center gap-2 px-3 py-2">
              <span className="font-mono text-sm break-all">{path}</span>
              {loaded.parsed.status !== null && (
                <Badge variant={HANDOFF_VARIANTS[loaded.parsed.status]}>
                  {t(`handoffStatus.${loaded.parsed.status}`)}
                </Badge>
              )}
            </summary>
            <div className="border-t p-3">
              <Markdown source={loaded.markdown} className="max-h-[32rem] overflow-y-auto" />
            </div>
          </details>
        </li>
      ))}
    </ul>
  );
}

function SessionPage({ session, warnings }: { session: SessionData; warnings: readonly string[] }) {
  const t = useTranslations("sessions");
  const tPlan = useTranslations("claudePlan");
  const identity = useIdentity();
  const now = useNow(60_000);
  const { view, detail } = session;
  const ownSession = detail.userId != null && detail.userId === identity.me.id;
  const timeline = useMemo(() => buildTimeline(view), [view]);
  const showBanner = view.idle && !view.ended && !detail.ended;
  // A plan held for approval waits for a person as a stopped turn does, but
  // has no last message to show, so it changes the badge and not the banner.
  const waiting = (view.idle || view.planWaiting) && !view.ended && !detail.ended;
  const lastEventAt = detail.lastEventAt ?? session.events[session.events.length - 1]?.at ?? null;
  const ended = view.ended || detail.ended;
  const state = sessionState({ ended, lastEventAt, createdAt: detail.createdAt }, now, waiting);

  return (
    <div className="flex flex-col gap-8">
      <header className="flex flex-col gap-3">
        <PageHeading
          title={sessionTitle(t, { title: detail.title ?? detail.sessionTitle })}
          back={{ href: "/", label: t("view.back") }}
          actions={<DeleteSession detail={detail} />}
          description={
            <div className="mt-1 flex flex-col gap-2">
              <div className="flex flex-wrap items-center gap-1.5">
                {detail.repositoryName && (
                  <Badge variant="secondary">
                    <RepositoryLink
                      repositoryId={detail.repositoryId}
                      name={detail.repositoryName}
                    />
                  </Badge>
                )}
                {detail.branch && (
                  <Badge variant="outline" className="font-mono font-normal">
                    {detail.branch}
                  </Badge>
                )}
                <SessionStateBadge state={state} ownSession={ownSession} />
                <ConfigReleaseBadge detail={detail} />
              </div>
              <IdentityWarning detail={detail} />
            </div>
          }
        />
        <dl className="grid grid-cols-2 gap-x-6 gap-y-2 text-sm sm:grid-cols-4 lg:grid-cols-7">
          {facts(t, tPlan, detail, now).map((fact: SessionFact) => (
            <div key={fact.label} className="flex min-w-0 flex-col">
              <dt className="text-muted-foreground text-xs">{fact.label}</dt>
              <dd className="truncate" title={fact.title}>
                {fact.value}
              </dd>
            </div>
          ))}
        </dl>
        <SessionLinks detail={detail} />
        <p className="text-muted-foreground text-sm">
          {t("view.subagents", { count: view.agents.length })}
          {lastEventAt !== null && (
            <>
              {" · "}
              {t.rich("view.lastActivity", {
                time: () => <RelativeTime value={lastEventAt} now={now} />,
              })}
            </>
          )}
          {ended && ` · ${t("view.ended")}`}
        </p>
      </header>

      {warnings.length > 0 && (
        <ul className="text-warning-text flex flex-col gap-1 text-sm" role="status">
          {warnings.map((text: string) => (
            <li key={text} className="flex items-start gap-2">
              <AlertTriangle className="mt-0.5 size-4 shrink-0" aria-hidden />
              <span>{text}</span>
            </li>
          ))}
        </ul>
      )}

      {showBanner && (
        <WaitingBanner
          message={view.lastAssistantMessage}
          ownSession={ownSession}
          userName={detail.userDisplayName ?? null}
        />
      )}

      <PageSection title={t("view.plansTitle")} description={t("view.plansDescription")}>
        <SessionPlansPanel sessionId={detail.sessionId} />
      </PageSection>

      <PageSection title={t("view.handoffsTitle")} description={t("view.handoffsDescription")}>
        <SessionHandoffs handoffs={session.handoffs} />
      </PageSection>

      <PageSection title={t("view.lessonsTitle")}>
        <SessionLessonsPanel sessionId={detail.sessionId} />
      </PageSection>

      <PageSection title={t("view.timelineTitle")}>
        <Timeline items={timeline} repositoryId={detail.repositoryId} />
      </PageSection>
    </div>
  );
}

function PageSection({
  title,
  description,
  children,
}: {
  title: string;
  description?: string;
  children: ReactNode;
}) {
  return (
    <section className="flex flex-col gap-3" aria-label={title}>
      <div className="flex flex-col gap-1">
        <h2 className="text-xl font-semibold">{title}</h2>
        {description && <p className="text-muted-foreground text-sm">{description}</p>}
      </div>
      {children}
    </section>
  );
}

/** The page's outline while the first load runs. */
export function SessionLoading() {
  const t = useTranslations("sessions.view");
  return (
    <div className="flex flex-col gap-8" aria-busy="true" aria-label={t("loading")}>
      <div className="bg-muted h-10 w-2/3 animate-pulse rounded-lg" />
      <div className="flex gap-2 overflow-hidden">
        {Array.from({ length: 6 }, (_, index: number) => (
          <div
            key={index}
            className="bg-muted h-24 w-40 shrink-0 animate-pulse rounded-xl border"
          />
        ))}
      </div>
      <div className="bg-muted h-64 animate-pulse rounded-xl" />
    </div>
  );
}

/** Shown between this user's delete and the move back to the wall. */
function SessionDeleted() {
  const t = useTranslations("sessions.view");
  return (
    <Card className="items-center py-12 text-center">
      <CardHeader className="w-full justify-items-center">
        <CardTitle className="text-lg">{t("deletedTitle")}</CardTitle>
        <CardDescription>{t("deletedDescription")}</CardDescription>
      </CardHeader>
      <CardContent>
        <Button asChild>
          <Link href="/">{t("backToSessions")}</Link>
        </Button>
      </CardContent>
    </Card>
  );
}

function SessionNotFound({ sessionId }: { sessionId: string }) {
  const t = useTranslations("sessions.view");
  return (
    <Card className="items-center py-12 text-center">
      <CardHeader className="w-full justify-items-center">
        <CardTitle className="text-lg">{t("notFoundTitle")}</CardTitle>
        <CardDescription>
          {sessionId === ""
            ? t("notFoundNoId")
            : t.rich("notFound", {
                id: sessionId,
                code: (chunks) => <code className="font-mono">{chunks}</code>,
              })}
        </CardDescription>
      </CardHeader>
      <CardContent>
        <Button asChild>
          <Link href="/">{t("backToSessions")}</Link>
        </Button>
      </CardContent>
    </Card>
  );
}

function SessionError({ message, onRetry }: { message: string; onRetry: () => void }) {
  const t = useTranslations("sessions.view");
  return (
    <Card role="alert" className="border-error/40 bg-error-light gap-4">
      <CardHeader>
        <CardTitle className="flex items-center gap-2 text-lg">
          <AlertTriangle className="text-error size-5" aria-hidden />
          {t("errorTitle")}
        </CardTitle>
        <CardDescription className="text-foreground">{message}</CardDescription>
      </CardHeader>
      <CardContent className="flex gap-2">
        <Button variant="outline" onClick={onRetry}>
          {t("retry")}
        </Button>
        <Button asChild variant="ghost">
          <Link href="/">{t("backToSessions")}</Link>
        </Button>
      </CardContent>
    </Card>
  );
}
