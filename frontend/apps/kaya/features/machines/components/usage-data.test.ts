import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import type { MachineUsageResponse } from "../schemas";
import {
  countdownText,
  resetClockText,
  usageDetailLines,
  usageView,
  windowDetailText,
  windowNames,
  windowValueText,
  windowView,
} from "./usage-data";

// The real English messages, typed as the app's provider types them, so each
// text is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "machines" });
const tTime = createTranslator({ locale: "en", messages, namespace: "time" });
const { fiveHour: FIVE_HOUR, weekly: WEEKLY } = windowNames(t);
const NO_ACCOUNT_TEXT = "Unknown: no Claude subscription reported";
const NO_SNAPSHOT_TEXT = "Unknown: no usage reported yet";

const NOW = Date.parse("2026-10-23T12:25:00Z");
const UTC = "UTC";

function clock(iso: string): string {
  return new Intl.DateTimeFormat(undefined, {
    timeZone: UTC,
    hour: "2-digit",
    minute: "2-digit",
  }).format(new Date(iso));
}

function known(overrides: Partial<MachineUsageResponse> = {}): MachineUsageResponse {
  return {
    state: "KNOWN",
    capturedAt: "2026-10-23T12:21:00Z",
    reportedByMachineId: "a1",
    reportedByMachineName: "ada-mini",
    sharedWith: [],
    fiveHour: { usedPercentage: 23.5, resetsAt: "2026-10-23T14:30:00Z", reset: false },
    sevenDay: { usedPercentage: "41.00", resetsAt: "2026-10-26T09:00:00Z", reset: false },
    ...overrides,
  };
}

describe("countdownText", () => {
  /** The reset countdown reads in minutes, hours or days, and under a minute rather than zero. */
  test("counts minutes, hours and days", () => {
    expect(countdownText(t, NOW + 30_000, NOW)).toBe("in under a minute");
    expect(countdownText(t, NOW + 12 * 60_000, NOW)).toBe("in 12 min");
    expect(countdownText(t, NOW + (2 * 60 + 5) * 60_000, NOW)).toBe("in 2 h 05 min");
    expect(countdownText(t, NOW + (3 * 24 + 4) * 3_600_000, NOW)).toBe("in 3 d 4 h");
  });
});

describe("resetClockText", () => {
  test("shows only the time for a reset today", () => {
    expect(resetClockText(Date.parse("2026-10-23T14:30:00Z"), NOW, UTC)).toBe(
      clock("2026-10-23T14:30:00Z")
    );
  });

  test("adds the weekday for a reset later this week", () => {
    const text = resetClockText(Date.parse("2026-10-26T09:00:00Z"), NOW, UTC);
    expect(text).toContain(clock("2026-10-26T09:00:00Z"));
    expect(text).not.toBe(clock("2026-10-26T09:00:00Z"));
  });
});

describe("usageView", () => {
  /** A known snapshot shows each window's rounded percentage, local reset time and countdown. */
  test("shows percentage, local reset time, countdown and age", () => {
    const view = usageView(t, tTime, known(), NOW, UTC);
    expect(view.kind).toBe("known");
    if (view.kind !== "known") return;
    const [fiveHour, weekly] = view.windows;
    expect(fiveHour).toEqual({
      kind: "used",
      label: "5-hour",
      shortLabel: "5h",
      percentage: 23.5,
      percentageText: "24%",
      resetText: `resets ${clock("2026-10-23T14:30:00Z")}, in 2 h 05 min`,
    });
    expect(weekly?.kind).toBe("used");
    if (weekly?.kind === "used") expect(weekly.percentageText).toBe("41%");
    expect(view.ageText).toBe("updated 4 min ago");
    expect(view.sharedText).toBeNull();
  });

  /** A window whose reset time has passed shows Reset at, not its old percentage. */
  test("turns a window into Reset at once the clock passes resetsAt", () => {
    const later = Date.parse("2026-10-23T14:30:00Z");
    const view = usageView(t, tTime, known(), later, UTC);
    if (view.kind !== "known") throw new Error("expected a known view");
    expect(view.windows[0]).toEqual({
      kind: "reset",
      label: "5-hour",
      shortLabel: "5h",
      resetText: `Reset at ${clock("2026-10-23T14:30:00Z")}`,
    });
  });

  /** The server's reset flag resets a window even when it sends no percentage. */
  test("trusts the server's reset flag with a null percentage", () => {
    const view = windowView(
      t,
      FIVE_HOUR,
      { usedPercentage: null, resetsAt: "2026-10-23T12:00:00Z", reset: true },
      NOW,
      UTC
    );
    expect(view.kind).toBe("reset");
  });

  /** No account and no snapshot each have their own text; no usage at all reads as no account. */
  test("renders both unknown texts", () => {
    expect(usageView(t, tTime, known({ state: "NO_ACCOUNT" }), NOW)).toEqual({
      kind: "unknown",
      text: NO_ACCOUNT_TEXT,
    });
    expect(usageView(t, tTime, known({ state: "NO_SNAPSHOT" }), NOW)).toEqual({
      kind: "unknown",
      text: NO_SNAPSHOT_TEXT,
    });
    expect(usageView(t, tTime, null, NOW)).toEqual({ kind: "unknown", text: NO_ACCOUNT_TEXT });
  });

  /** A shared account names the machines that share it and the machine whose report is shown. */
  test("names the machines sharing the account and the reporter", () => {
    const view = usageView(
      t,
      tTime,
      known({
        sharedWith: [
          { machineId: "a2", machineName: "ada-studio" },
          { machineId: "a3", machineName: "ada-laptop" },
        ],
      }),
      NOW,
      UTC
    );
    if (view.kind !== "known") throw new Error("expected a known view");
    expect(view.sharedText).toBe("Shared with ada-studio, ada-laptop · reported by ada-mini");
  });

  /** A window the machine did not report is marked missing, not shown as zero. */
  test("marks a window the machine did not report", () => {
    const view = usageView(t, tTime, known({ sevenDay: null }), NOW, UTC);
    if (view.kind !== "known") throw new Error("expected a known view");
    expect(view.windows[1]).toEqual({ kind: "missing", label: "Weekly", shortLabel: "Week" });
  });
});

describe("compact usage cell", () => {
  const RESETS_TODAY = clock("2026-10-23T14:30:00Z");

  test("names the windows 5h and Week", () => {
    expect(FIVE_HOUR).toEqual({ label: "5-hour", shortLabel: "5h" });
    expect(WEEKLY).toEqual({ label: "Weekly", shortLabel: "Week" });
  });

  /** The compact cell never shows an old percentage once its window has reset. */
  test("shows the percentage beside a used window, reset after its reset, a dash when missing", () => {
    const used = windowView(t, FIVE_HOUR, known().fiveHour, NOW, UTC);
    const reset = windowView(
      t,
      FIVE_HOUR,
      { usedPercentage: null, resetsAt: "2026-10-23T12:00:00Z", reset: true },
      NOW,
      UTC
    );
    const missing = windowView(t, WEEKLY, null, NOW, UTC);
    expect(windowValueText(t, used)).toBe("24%");
    expect(windowValueText(t, reset)).toBe("reset");
    expect(windowValueText(t, missing)).toBeNull();
  });

  /** Each window's tooltip line holds its percentage, reset time and countdown, or Not reported. */
  test("puts the percentage, reset time and countdown of each window in the tooltip", () => {
    expect(windowDetailText(t, windowView(t, FIVE_HOUR, known().fiveHour, NOW, UTC))).toBe(
      `5-hour: 24%, resets ${RESETS_TODAY}, in 2 h 05 min`
    );
    expect(
      windowDetailText(
        t,
        windowView(
          t,
          FIVE_HOUR,
          { usedPercentage: null, resetsAt: "2026-10-23T12:00:00Z", reset: true },
          NOW,
          UTC
        )
      )
    ).toBe(`5-hour: Reset at ${clock("2026-10-23T12:00:00Z")}`);
    expect(windowDetailText(t, windowView(t, WEEKLY, null, NOW, UTC))).toBe("Weekly: Not reported");
  });

  /** The tooltip lists both windows, the snapshot's age and the sharing machines, in that order. */
  test("lists both windows, the snapshot's age and the sharing machines as tooltip lines", () => {
    const view = usageView(
      t,
      tTime,
      known({ sharedWith: [{ machineId: "a2", machineName: "ada-studio" }], sevenDay: null }),
      NOW,
      UTC
    );
    if (view.kind !== "known") throw new Error("expected a known view");
    expect(usageDetailLines(t, view)).toEqual([
      `5-hour: 24%, resets ${RESETS_TODAY}, in 2 h 05 min`,
      "Weekly: Not reported",
      "Updated 4 min ago",
      "Shared with ada-studio · reported by ada-mini",
    ]);
  });

  /** The tooltip leaves out the age and sharing lines when there is nothing to say. */
  test("leaves out the age and the sharing line when there are none", () => {
    const view = usageView(t, tTime, known({ capturedAt: null }), NOW, UTC);
    if (view.kind !== "known") throw new Error("expected a known view");
    expect(usageDetailLines(t, view)).toHaveLength(2);
  });
});
