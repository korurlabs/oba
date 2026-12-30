import Link from "next/link";
import { useTranslations } from "next-intl";

import { dateTimeText, type TimeTranslator } from "@/lib/format-time";
import { cn } from "@/lib/utils";

/** The translator of the `entityLinks` messages, the fallback words of the links below. */
export type EntityLinksTranslator = ReturnType<typeof useTranslations<"entityLinks">>;

/** The sessions wall filtered on one person's sessions. */
export function personSessionsHref(userId: string): string {
  return `/?userId=${encodeURIComponent(userId)}`;
}

/** The sessions wall filtered on the sessions that ran under one Claude account. */
export function accountSessionsHref(accountId: string): string {
  return `/?accountId=${encodeURIComponent(accountId)}`;
}

/** The runs list filtered on one agent's runs. */
export function agentRunsHref(userId: string): string {
  return `/runs?agentUserId=${encodeURIComponent(userId)}`;
}

export function repositoryHref(repositoryId: string): string {
  return `/repositories/${encodeURIComponent(repositoryId)}`;
}

export function accountHref(accountId: string): string {
  return `/accounts/${encodeURIComponent(accountId)}`;
}

export function machineHref(machineId: string): string {
  return `/machines/${encodeURIComponent(machineId)}`;
}

/** The packs page with one pack selected, the pack its `pack` query value names. */
export function packsPageHref(packId: string): string {
  return `/packs?pack=${encodeURIComponent(packId)}`;
}

/** The session page, which takes the Claude Code session id, not Skills' row id. */
export function sessionHref(sessionId: string): string {
  return `/sessions/${encodeURIComponent(sessionId)}`;
}

/**
 * A session as a reader recognizes it: its title, else the moment it started
 * in the viewer's zone, as "Session of 23 Oct 2026, 14:30". A Claude Code id
 * means nothing to a reader, so it is never the label.
 */
export function sessionLabel(
  t: EntityLinksTranslator,
  tTime: TimeTranslator,
  session: { title?: string | null; startedAt?: string | null }
): string {
  const title = session.title?.trim();
  if (title) return title;
  if (session.startedAt) return t("sessionOf", { date: dateTimeText(tTime, session.startedAt) });
  return t("untitledSession");
}

/** An id that can be linked; a missing or blank one leaves the reference as plain text. */
function linkableId(id: string | null | undefined): string | null {
  const trimmed = id?.trim() ?? "";
  return trimmed === "" ? null : trimmed;
}

/** A name to show; the fallback word when the reference came without one, never its id. */
function shownName(name: string | null | undefined, fallback: string): string {
  return name?.trim() || fallback;
}

function EntityLink({
  href,
  label,
  title,
  className,
}: {
  href: string | null;
  label: string;
  title?: string;
  className?: string;
}) {
  if (href === null) {
    return (
      <span className={className} title={title}>
        {label}
      </span>
    );
  }
  return (
    <Link href={href} title={title} className={cn("hover:underline", className)}>
      {label}
    </Link>
  );
}

export type UserLinkProps = {
  userId: string | null | undefined;
  name: string | null | undefined;
  /**
   * The user is an agent. An agent works ticket by ticket, and its runs show
   * each ticket with its state, pull request and session, so its link opens
   * its runs; a person's opens the wall filtered on them.
   */
  agent?: boolean;
  className?: string;
};

/** A person or an agent by name, linked to their sessions or runs; "Unknown user" without a name. */
export function UserLink({ userId, name, agent = false, className }: UserLinkProps) {
  const t = useTranslations("entityLinks");
  const label = shownName(name, t("unknownUser"));
  const id = linkableId(userId);
  if (id === null) return <EntityLink href={null} label={label} className={className} />;
  return (
    <EntityLink
      href={agent ? agentRunsHref(id) : personSessionsHref(id)}
      label={label}
      title={t(agent ? "agentRuns" : "personSessions", { name: label })}
      className={className}
    />
  );
}

export type RepositoryLinkProps = {
  repositoryId: string | null | undefined;
  name: string | null | undefined;
  className?: string;
};

/** A repository by name, linked to its page. */
export function RepositoryLink({ repositoryId, name, className }: RepositoryLinkProps) {
  const t = useTranslations("entityLinks");
  const id = linkableId(repositoryId);
  return (
    <EntityLink
      href={id === null ? null : repositoryHref(id)}
      label={shownName(name, t("unknownRepository"))}
      className={className}
    />
  );
}

export type AccountLinkProps = {
  accountId: string | null | undefined;
  /** What names the account to a reader, usually its email. */
  label: string | null | undefined;
  className?: string;
};

/** A Claude account, linked to its page. */
export function AccountLink({ accountId, label, className }: AccountLinkProps) {
  const t = useTranslations("entityLinks");
  const id = linkableId(accountId);
  return (
    <EntityLink
      href={id === null ? null : accountHref(id)}
      label={shownName(label, t("unknownAccount"))}
      className={className}
    />
  );
}

export type MachineLinkProps = {
  machineId: string | null | undefined;
  name: string | null | undefined;
  className?: string;
};

/** A machine by name, linked to its page. */
export function MachineLink({ machineId, name, className }: MachineLinkProps) {
  const t = useTranslations("entityLinks");
  const id = linkableId(machineId);
  return (
    <EntityLink
      href={id === null ? null : machineHref(id)}
      label={shownName(name, t("unknownMachine"))}
      className={className}
    />
  );
}

export type PackLinkProps = {
  packId: string | null | undefined;
  name: string | null | undefined;
  className?: string;
};

/** A pack by name, linked to the packs page with that pack selected. */
export function PackLink({ packId, name, className }: PackLinkProps) {
  const t = useTranslations("entityLinks");
  const id = linkableId(packId);
  return (
    <EntityLink
      href={id === null ? null : packsPageHref(id)}
      label={shownName(name, t("unknownPack"))}
      className={className}
    />
  );
}

export type SessionLinkProps = {
  /** The Claude Code session id, which the session page takes. */
  sessionId: string | null | undefined;
  title: string | null | undefined;
  startedAt: string | null | undefined;
  className?: string;
};

/**
 * A session by its title, else the moment it started, linked to its page. The
 * label is also the hover title, so a title cut short by a narrow cell can
 * still be read whole.
 */
export function SessionLink({ sessionId, title, startedAt, className }: SessionLinkProps) {
  const t = useTranslations("entityLinks");
  const tTime = useTranslations("time");
  const label = sessionLabel(t, tTime, { title, startedAt });
  const id = linkableId(sessionId);
  return (
    <EntityLink
      href={id === null ? null : sessionHref(id)}
      label={label}
      title={label}
      className={className}
    />
  );
}
