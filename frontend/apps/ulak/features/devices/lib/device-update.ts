import { todayDateOnly } from "@oba/shared/lib/date-only";
import { DeviceStatus, type DeviceUpdate } from "../schemas";

/** Apple's install states that the summary names; any other is shown verbatim. */
const KNOWN_STATES: ReadonlySet<string> = new Set([
  "downloading",
  "installing",
  "none",
  "prepared",
  "failed",
]);

export type DeviceUpdateSummary =
  | { kind: "unknown" }
  | { kind: "enrollmentPending" }
  | { kind: "unenrolled" }
  | { kind: "failed" }
  | { kind: "downloading"; version: string | null }
  | { kind: "installing"; version: string | null }
  | { kind: "overdue"; version: string; deadlineDay: string }
  | { kind: "due"; version: string; deadlineDay: string }
  | { kind: "available"; version: string }
  | { kind: "reported"; installState: string }
  | { kind: "upToDate" };

type UpdateVariant = "success" | "warning" | "muted" | "info" | "error";

/**
 * A Mac on the required version reads green, one busy downloading or
 * installing blue, one still to install before its deadline amber, a failed
 * install or a passed deadline red, and anything Ulak cannot judge or no
 * longer enforces grey, as the device status does for a Mac not managed.
 */
export const UPDATE_SUMMARY_VARIANTS = {
  unknown: "muted",
  enrollmentPending: "muted",
  unenrolled: "muted",
  failed: "error",
  downloading: "info",
  installing: "info",
  overdue: "error",
  due: "warning",
  available: "muted",
  reported: "muted",
  upToDate: "success",
} as const satisfies Record<DeviceUpdateSummary["kind"], UpdateVariant>;

/**
 * Whether a macOS version such as 15.1.2 is at least another, part by part.
 * Null when either is not a dotted number, so an odd version is never read as
 * up to date.
 */
export function isMacosVersionAtLeast(version: string, minimum: string): boolean | null {
  const parse = (value: string) =>
    /^\d+(\.\d+)*$/.test(value) ? value.split(".").map(Number) : null;
  const actual = parse(version);
  const wanted = parse(minimum);
  if (!actual || !wanted) return null;
  for (let index = 0; index < Math.max(actual.length, wanted.length); index++) {
    const difference = (actual[index] ?? 0) - (wanted[index] ?? 0);
    if (difference !== 0) return difference > 0;
  }
  return true;
}

/**
 * One verdict on a Mac's update state. Only an enrolled Mac takes the
 * organization's update and reports on it, so a Mac whose enrollment has not
 * completed or whose management ended gets a grey verdict of its own: its
 * last report is no longer current and the deadline cannot be enforced on it,
 * so it never reads as busy, due or overdue. For an enrolled Mac a failure, a download and an install
 * under way come first, because they say what the Mac is doing now. Prepared
 * is not under way: the update is downloaded and waits for an install that
 * has not started, so the deadline still applies to that Mac. Then a Mac below
 * the organization's target is due by the deadline day, or overdue once that
 * day has passed on the viewer's calendar (the Mac installs at the end of the
 * deadline day on its own clock, so the day itself still counts as due). A
 * Mac with nothing reported and no target is unknown, never up to date, and
 * so is a prepared update whose version the Mac did not name.
 */
export function summarizeUpdate(
  update: DeviceUpdate | null,
  osVersion: string | null,
  status: DeviceStatus,
  today: string = todayDateOnly()
): DeviceUpdateSummary {
  if (status === DeviceStatus.PENDING) return { kind: "enrollmentPending" };
  if (status === DeviceStatus.UNENROLLED) return { kind: "unenrolled" };
  if (!update) return { kind: "unknown" };
  const { installState, pendingVersion, targetVersion, deadlineDay } = update;

  if (installState === "failed") return { kind: "failed" };
  if (installState === "downloading" || installState === "installing") {
    return { kind: installState, version: pendingVersion ?? targetVersion };
  }

  if (targetVersion && deadlineDay) {
    const onTarget = osVersion ? isMacosVersionAtLeast(osVersion, targetVersion) : null;
    if (onTarget !== true) {
      const kind = deadlineDay < today ? "overdue" : "due";
      return { kind, version: targetVersion, deadlineDay };
    }
  }

  if (installState && !KNOWN_STATES.has(installState)) return { kind: "reported", installState };
  if (pendingVersion) return { kind: "available", version: pendingVersion };
  if (installState === "prepared") return { kind: "unknown" };
  if (!installState && !targetVersion) return { kind: "unknown" };
  return { kind: "upToDate" };
}
