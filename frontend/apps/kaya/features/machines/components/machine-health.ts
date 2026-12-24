import type { useTranslations } from "next-intl";

import type { MachineResponse } from "../schemas";

/** The translator of the `machines` messages. */
type MachinesTranslator = ReturnType<typeof useTranslations<"machines">>;

const DAY_MS = 24 * 60 * 60 * 1000;

/**
 * A token that expires within this many days is flagged, so its owner can
 * rotate it before the machine stops recording. A person's token gets no
 * expiry alert from the platform, so this list is where the admin sees it.
 */
export const TOKEN_EXPIRY_WARNING_DAYS = 30;

/** A machine that sent no session data for this many days reads as silent. */
export const SILENT_AFTER_DAYS = 14;

/**
 * Whether the machine still records, read from what the list already holds.
 * "Active" in the API only means "not retired": a machine whose token was
 * revoked or expired, or that never sent data, is still active but records
 * nothing, and that is what an admin opens this page to find.
 */
export type MachineHealth =
  | { kind: "retired" }
  | { kind: "noToken" }
  | { kind: "tokenExpired"; days: number }
  | { kind: "waiting" }
  | { kind: "tokenExpiring"; days: number }
  | { kind: "silent"; days: number }
  | { kind: "recording" };

export type MachineHealthKind = MachineHealth["kind"];

/** An instant as milliseconds, or null for a missing or unreadable value. */
function instant(iso: string | null | undefined): number | null {
  if (iso === null || iso === undefined) return null;
  const value = Date.parse(iso);
  return Number.isNaN(value) ? null : value;
}

/**
 * The machine's health, first match wins: retired, no live token, token
 * expired, no data yet, token expiring soon, silent, recording. The API
 * returns an expired token as the machine's token (it only drops revoked
 * ones), so the expiry is checked here and never read as "Active".
 */
export function machineHealth(
  machine: Pick<MachineResponse, "status" | "token" | "lastSeenAt">,
  now: number
): MachineHealth {
  if (machine.status === "RETIRED") return { kind: "retired" };
  if (machine.token === null || machine.token === undefined) return { kind: "noToken" };
  const expiresAt = instant(machine.token.expiresAt);
  if (expiresAt !== null && expiresAt <= now) {
    return { kind: "tokenExpired", days: Math.floor((now - expiresAt) / DAY_MS) };
  }
  const lastSeenAt = instant(machine.lastSeenAt);
  if (machine.lastSeenAt === null || machine.lastSeenAt === undefined) return { kind: "waiting" };
  if (expiresAt !== null && expiresAt - now < TOKEN_EXPIRY_WARNING_DAYS * DAY_MS) {
    return { kind: "tokenExpiring", days: Math.floor((expiresAt - now) / DAY_MS) };
  }
  if (lastSeenAt !== null && now - lastSeenAt >= SILENT_AFTER_DAYS * DAY_MS) {
    return { kind: "silent", days: Math.floor((now - lastSeenAt) / DAY_MS) };
  }
  return { kind: "recording" };
}

/** Whole days until the token expires, 0 within the last day; null once expired or unreadable. */
export function tokenDaysLeft(expiresAt: string | null | undefined, now: number): number | null {
  const value = instant(expiresAt);
  if (value === null || value <= now) return null;
  return Math.floor((value - now) / DAY_MS);
}

/** Whether no session data arrived for `SILENT_AFTER_DAYS` days, so the time reads as stale. */
export function isStale(lastSeenAt: string | null | undefined, now: number): boolean {
  const value = instant(lastSeenAt);
  return value !== null && now - value >= SILENT_AFTER_DAYS * DAY_MS;
}

/** The badge color per health: red for no recording, amber for soon or quiet, green for recording. */
export const HEALTH_VARIANTS: Readonly<
  Record<MachineHealthKind, "muted" | "error" | "info" | "warning" | "success">
> = {
  retired: "muted",
  noToken: "error",
  tokenExpired: "error",
  waiting: "info",
  tokenExpiring: "warning",
  silent: "warning",
  recording: "success",
};

/**
 * The health as a short badge label; a cloud key says "key" where a machine
 * says "token". The credential is only a selector, so the messages hold the
 * words and a translation can word both.
 */
export function healthLabel(
  t: MachinesTranslator,
  health: MachineHealth,
  cloudKey: boolean
): string {
  const credential = cloudKey ? "key" : "token";
  switch (health.kind) {
    case "retired":
      return t("health.retired");
    case "noToken":
      return t("health.noToken", { credential });
    case "tokenExpired":
      return t("health.tokenExpired", { credential });
    case "waiting":
      return t("health.waiting");
    case "tokenExpiring":
      return t("health.tokenExpiring", { credential, days: health.days });
    case "silent":
      return t("health.silent", { days: health.days });
    case "recording":
      return t("health.recording");
  }
}

/** One sentence that says what the health means and what to do, for the badge's hover text. */
export function healthDescription(
  t: MachinesTranslator,
  health: MachineHealth,
  cloudKey: boolean
): string {
  const credential = cloudKey ? "key" : "token";
  return t(`health.descriptions.${health.kind}`, { credential });
}

/** How many machines stop recording soon and how many record nothing now, for the list's summary. */
export function healthCounts(
  machines: readonly Pick<MachineResponse, "status" | "token" | "lastSeenAt">[],
  now: number
): { expiring: number; broken: number } {
  let expiring = 0;
  let broken = 0;
  for (const machine of machines) {
    const kind = machineHealth(machine, now).kind;
    if (kind === "tokenExpiring") expiring += 1;
    if (kind === "noToken" || kind === "tokenExpired") broken += 1;
  }
  return { expiring, broken };
}
