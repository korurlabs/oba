import Link from "next/link";
import { AlertTriangle, Cpu, GitPullRequest, Ticket, User } from "lucide-react";
import { useTranslations } from "next-intl";

import {
  AccountLink,
  MachineLink,
  RelativeTime,
  RepositoryLink,
  UserLink,
  sessionHref,
} from "@/components/common";
import { Badge } from "@oba/ui/sky/badge";
import { Card, CardContent, CardFooter, CardHeader, CardTitle } from "@oba/ui/sky/card";
import { safeHttpsUrl } from "@/features/agent-runs/lib/agent-run-state";
import { accountPlanText } from "@/lib/claude-plan";
import { useIdentity } from "@/lib/identity/identity-context";

import type { SessionLinkResponse, SessionListResponse } from "../schemas";
import { SessionStateBadge } from "./session-state-badge";
import { linkText, sessionState, sessionTitle } from "./wall-data";

export type SessionTileProps = {
  session: SessionListResponse;
  /** The current time in milliseconds, from the wall's `useNow`, for the ages and the idle state. */
  now: number;
};

/**
 * The card's own links sit above the title link that covers the card, so a
 * click on a repository, person, machine or pull request opens that and a
 * click anywhere else opens the session. Texts with a hover title sit above
 * it too, so the title can be read.
 */
const ABOVE_CARD_LINK = "relative z-10";

function LinkBadge({ link }: { link: SessionLinkResponse }) {
  const Icon = link.kind === "PULL_REQUEST" ? GitPullRequest : Ticket;
  const badge = (
    <Badge variant="outline" className="font-mono font-normal">
      <Icon className="size-3" aria-hidden />
      {linkText(link)}
    </Badge>
  );
  // The link comes from the recorded session, so only an https address opens.
  const url = safeHttpsUrl(link.url);
  return url ? (
    <a href={url} target="_blank" rel="noreferrer" className={ABOVE_CARD_LINK}>
      {badge}
    </a>
  ) : (
    badge
  );
}

/** One session as a card on the wall; the title's link covers the card. */
export function SessionTile({ session, now }: SessionTileProps) {
  const t = useTranslations("sessions");
  const tPlan = useTranslations("claudePlan");
  const identity = useIdentity();
  const plan = accountPlanText(tPlan, session);
  const lastEventAt = session.lastEventAt ?? session.createdAt;
  const ownSession = session.userId != null && session.userId === identity.me.id;
  // The plan links to the account it belongs to, so the hover names that account too.
  const accountTitle = [session.accountEmail, plan]
    .filter((part): part is string => typeof part === "string" && part.trim() !== "")
    .join(" · ");

  return (
    <Card className="hover:border-primary/60 has-[a:focus-visible]:ring-ring/50 relative h-full gap-4 py-5 transition-colors hover:shadow-md has-[a:focus-visible]:ring-[3px]">
      <CardHeader className="gap-3 px-5">
        <div className="flex min-h-5 flex-wrap items-center gap-1.5">
          {session.repositoryName && (
            <Badge variant="secondary" className={ABOVE_CARD_LINK}>
              <RepositoryLink repositoryId={session.repositoryId} name={session.repositoryName} />
            </Badge>
          )}
          {session.links.map((link: SessionLinkResponse) => (
            <LinkBadge key={link.id} link={link} />
          ))}
        </div>
        <CardTitle className="line-clamp-3 text-lg leading-snug font-semibold break-words">
          <Link
            href={sessionHref(session.sessionId)}
            className="outline-none after:absolute after:inset-0 after:rounded-xl"
          >
            {sessionTitle(t, session)}
          </Link>
        </CardTitle>
        {session.branch && (
          <p className="text-muted-foreground truncate font-mono text-xs" title={session.branch}>
            {session.branch}
          </p>
        )}
      </CardHeader>

      <CardContent className="mt-auto flex flex-col gap-3 px-5">
        {session.identityConflictUserDisplayName && (
          <p
            className={`text-warning-text flex items-start gap-1.5 text-xs ${ABOVE_CARD_LINK}`}
            role="status"
            title={t("identity.hint")}
          >
            <AlertTriangle className="mt-0.5 size-3.5 shrink-0" aria-hidden />
            <span>
              {t.rich("identity.belongsTo", {
                user: () => (
                  <UserLink
                    userId={session.identityConflictUserId}
                    name={session.identityConflictUserDisplayName}
                    agent={session.identityConflictUserKind === "AGENT"}
                  />
                ),
              })}
            </span>
          </p>
        )}
        <div className="flex flex-wrap items-center gap-2">
          <SessionStateBadge
            state={sessionState(session, now, session.waiting ?? false)}
            ownSession={ownSession}
          />
        </div>
        <dl className="text-muted-foreground grid gap-1 text-xs">
          <div className="flex min-w-0 items-center gap-1.5">
            <dt className="sr-only">{t("tile.user")}</dt>
            <User className="size-3.5 shrink-0" aria-hidden />
            <dd className="truncate">
              <UserLink
                userId={session.userId}
                name={session.userDisplayName}
                agent={session.userKind === "AGENT"}
                className={ABOVE_CARD_LINK}
              />
            </dd>
          </div>
          <div className="flex min-w-0 items-center gap-1.5">
            <dt className="sr-only">{t("tile.machine")}</dt>
            <Cpu className="size-3.5 shrink-0" aria-hidden />
            <dd className="truncate">
              <MachineLink
                machineId={session.machineId}
                name={session.machineName}
                className={ABOVE_CARD_LINK}
              />
              {session.model && <span> · {session.model}</span>}
            </dd>
          </div>
        </dl>
      </CardContent>

      <CardFooter className="text-muted-foreground justify-between gap-2 border-t px-5 pt-4 text-xs [.border-t]:pt-4">
        <span className={`truncate ${ABOVE_CARD_LINK}`} title={accountTitle || undefined}>
          <AccountLink accountId={session.accountId} label={plan ?? t("tile.planUnknown")} />
        </span>
        <RelativeTime value={lastEventAt} now={now} className={`shrink-0 ${ABOVE_CARD_LINK}`} />
      </CardFooter>
    </Card>
  );
}
