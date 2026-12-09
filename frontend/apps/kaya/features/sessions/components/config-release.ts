import { releaseHref } from "@/features/scope/components/scope-data";

import type { SessionDetailResponse, ConfigReleaseState } from "../schemas";
import type { SessionsTranslator } from "./wall-data";

export type BadgeVariant = "success" | "info" | "warning" | "error" | "muted";

/** How the session header shows the config release the session ran under. */
export type ConfigReleaseView = {
  /** "Config release 7", or what stands in for a release the session did not have. */
  label: string;
  /** The release's delivered paths; null when the session names no known release. */
  href: string | null;
  state: { text: string; variant: BadgeVariant; description: string } | null;
  /** "Delivered by the launcher" or "by the hook"; null when not reported. */
  deliveredBy: string | null;
};

const STATE_VARIANTS: Readonly<Record<ConfigReleaseState, BadgeVariant>> = {
  FRESH: "success",
  CACHED: "info",
  STALE: "warning",
  NONE: "muted",
  UNVERIFIED: "error",
};

/**
 * The release badge of a session. A session recorded before delivery reports no
 * state at all, which differs from a session that reported running without a
 * release (NONE).
 */
export function configReleaseView(
  t: SessionsTranslator,
  detail: Pick<
    SessionDetailResponse,
    "repositoryId" | "releaseNumber" | "releaseState" | "deliveredBy"
  >
): ConfigReleaseView {
  const state = detail.releaseState ?? null;
  const number = detail.releaseNumber ?? null;
  const deliveredBy = detail.deliveredBy ? t(`release.deliveredBy.${detail.deliveredBy}`) : null;
  if (state === null) {
    return { label: t("release.notReported"), href: null, state: null, deliveredBy };
  }
  const known = number !== null && state !== "NONE" && state !== "UNVERIFIED";
  const label = known
    ? t("release.number", { number: String(number) })
    : t(state === "NONE" ? "release.none" : "release.unknown");
  const href = known && detail.repositoryId ? releaseHref(detail.repositoryId, number) : null;
  const view = {
    text: t(`release.state.${state}`),
    variant: STATE_VARIANTS[state],
    description: t(`release.stateDescription.${state}`),
  };
  return { label, href, state: view, deliveredBy };
}
