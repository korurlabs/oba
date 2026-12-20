import type { useTranslations } from "next-intl";

import { planTierText, type ClaudePlanTranslator } from "@/lib/claude-plan";

import type {
  SessionFilterSubscription,
  SessionLinkResponse,
  SessionListResponse,
} from "../schemas";

/** The translator of the session texts, for code outside a component. */
export type SessionsTranslator = ReturnType<typeof useTranslations<"sessions">>;

/**
 * How long a session may stay silent before it reads as idle. Only the
 * recorder ends a session, so one whose terminal was closed or whose machine
 * went to sleep never ends; without this it would read as running for days.
 */
export const IDLE_AFTER_MS = 30 * 60_000;

/**
 * Where a session stands: running while it records events, waiting when
 * Claude finished its turn and waits for a reply, idle when it has been
 * silent for a while without ending, and ended once the recorder saw it end.
 */
export type SessionState = "running" | "waiting" | "idle" | "ended";

/**
 * The session's state at `now`. Waiting comes from the session's events, which
 * only its own page reads, so the wall passes nothing for it. A session that
 * waits for a reply stays waiting while silent: the reply is still owed.
 */
export function sessionState(
  session: Pick<SessionListResponse, "ended" | "lastEventAt" | "createdAt">,
  now: number,
  waiting = false
): SessionState {
  if (session.ended) return "ended";
  if (waiting) return "waiting";
  const lastEventAt = Date.parse(session.lastEventAt ?? session.createdAt);
  if (!Number.isNaN(lastEventAt) && now - lastEventAt >= IDLE_AFTER_MS) return "idle";
  return "running";
}

/** The title to show: the session's own, else a fixed text. */
export function sessionTitle(t: SessionsTranslator, session: { title?: string | null }): string {
  return session.title?.trim() || t("untitled");
}

const PULL_REQUEST_URL = /^https:\/\/github\.com\/[^/\s]+\/([^/\s]+)\/pull\/([0-9]+)/;

/**
 * A pull request as "repo#12", so the number says where it lives, and a
 * ticket as its key. A pull request reference that is not a GitHub URL keeps
 * its last segment.
 */
export function linkText(link: Pick<SessionLinkResponse, "kind" | "reference">): string {
  if (link.kind !== "PULL_REQUEST") return link.reference;
  const match = PULL_REQUEST_URL.exec(link.reference);
  if (match) return `${match[1]}#${match[2]}`;
  return `#${link.reference.split("/").pop()}`;
}

/**
 * The option text of a subscription in the wall's select: its Claude
 * organization and readable plan, as "Acme (Max 20x)". An organization
 * without a name reads as unnamed, never as its id.
 */
export function subscriptionOptionLabel(
  t: SessionsTranslator,
  tPlan: ClaudePlanTranslator,
  subscription: SessionFilterSubscription
): string {
  const tier = planTierText(tPlan, subscription);
  const name = subscription.name?.trim() || t("filters.unnamedSubscription");
  return tier ? `${name} (${tier})` : name;
}
