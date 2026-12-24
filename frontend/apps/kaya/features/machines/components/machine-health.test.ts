import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import type { MachineResponse } from "../schemas";
import {
  healthCounts,
  healthDescription,
  healthLabel,
  isStale,
  machineHealth,
  tokenDaysLeft,
  type MachineHealth,
} from "./machine-health";

// The real English messages, typed as the app's provider types them, so each
// text is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "machines" });

const NOW = Date.parse("2026-12-20T12:00:00Z");
const DAY = 24 * 60 * 60 * 1000;

function iso(offsetDays: number): string {
  return new Date(NOW + offsetDays * DAY).toISOString();
}

type HealthInput = Pick<MachineResponse, "status" | "token" | "lastSeenAt">;

function machine(overrides: Partial<HealthInput> = {}): HealthInput {
  return {
    status: "ACTIVE",
    token: {
      id: "t-1",
      tokenPrefix: "kyt_abc",
      createdAt: iso(-100),
      lastUsedAt: iso(-1),
      expiresAt: iso(200),
    },
    lastSeenAt: iso(-1),
    ...overrides,
  };
}

function withExpiry(expiresAt: string): Partial<HealthInput> {
  return { token: { ...machine().token!, expiresAt } };
}

describe("machineHealth", () => {
  test("a machine with a valid token and fresh data is recording", () => {
    expect(machineHealth(machine(), NOW)).toEqual({ kind: "recording" });
  });

  test("a retired machine is retired, whatever its token says", () => {
    expect(machineHealth(machine({ status: "RETIRED", token: null }), NOW).kind).toBe("retired");
  });

  /** A revoked token is left out by the API, so the machine has none and records nothing. */
  test("an active machine without a token has no token, never Active", () => {
    expect(machineHealth(machine({ token: null }), NOW).kind).toBe("noToken");
    expect(machineHealth(machine({ token: undefined }), NOW).kind).toBe("noToken");
  });

  /** The API still returns an expired token, so the expiry is checked here. */
  test("an expired token reads as expired, with the days since", () => {
    expect(machineHealth(machine(withExpiry(iso(-3.5))), NOW)).toEqual({
      kind: "tokenExpired",
      days: 3,
    });
    expect(machineHealth(machine(withExpiry(iso(0))), NOW).kind).toBe("tokenExpired");
  });

  test("an expired token wins over missing data", () => {
    const health = machineHealth(machine({ ...withExpiry(iso(-1)), lastSeenAt: null }), NOW);
    expect(health.kind).toBe("tokenExpired");
  });

  test("a machine that never sent data is waiting for its first data", () => {
    expect(machineHealth(machine({ lastSeenAt: null }), NOW).kind).toBe("waiting");
  });

  test("a token that expires within 30 days is flagged with the days left", () => {
    expect(machineHealth(machine(withExpiry(iso(12.5))), NOW)).toEqual({
      kind: "tokenExpiring",
      days: 12,
    });
    expect(machineHealth(machine(withExpiry(iso(31))), NOW).kind).toBe("recording");
  });

  test("no data for 14 days reads as silent, with the days", () => {
    expect(machineHealth(machine({ lastSeenAt: iso(-20) }), NOW)).toEqual({
      kind: "silent",
      days: 20,
    });
    expect(machineHealth(machine({ lastSeenAt: iso(-13) }), NOW).kind).toBe("recording");
  });
});

describe("isStale", () => {
  test("is true from 14 days without data, false before and without a time", () => {
    expect(isStale(iso(-14), NOW)).toBe(true);
    expect(isStale(iso(-13), NOW)).toBe(false);
    expect(isStale(null, NOW)).toBe(false);
    expect(isStale("not a date", NOW)).toBe(false);
  });
});

describe("tokenDaysLeft", () => {
  test("gives whole days left, 0 within the last day, null once expired", () => {
    expect(tokenDaysLeft(iso(23.6), NOW)).toBe(23);
    expect(tokenDaysLeft(iso(0.2), NOW)).toBe(0);
    expect(tokenDaysLeft(iso(-1), NOW)).toBeNull();
    expect(tokenDaysLeft(null, NOW)).toBeNull();
  });
});

describe("healthLabel", () => {
  const cases: [MachineHealth, boolean, string][] = [
    [{ kind: "retired" }, false, "Retired"],
    [{ kind: "noToken" }, false, "No token"],
    [{ kind: "noToken" }, true, "No key"],
    [{ kind: "tokenExpired", days: 3 }, false, "Token expired"],
    [{ kind: "tokenExpired", days: 3 }, true, "Key expired"],
    [{ kind: "waiting" }, false, "Waiting for first data"],
    [{ kind: "tokenExpiring", days: 0 }, false, "Token expires within a day"],
    [{ kind: "tokenExpiring", days: 1 }, false, "Token expires in 1 day"],
    [{ kind: "tokenExpiring", days: 12 }, true, "Key expires in 12 days"],
    [{ kind: "silent", days: 20 }, false, "No data for 20 days"],
    [{ kind: "recording" }, false, "Recording"],
  ];
  for (const [health, cloudKey, label] of cases) {
    test(`reads "${label}"`, () => {
      expect(healthLabel(t, health, cloudKey)).toBe(label);
    });
  }

  test("every health has a description that names the credential", () => {
    expect(healthDescription(t, { kind: "noToken" }, true)).toContain("key");
    expect(healthDescription(t, { kind: "tokenExpired", days: 1 }, false)).toContain("token");
  });
});

describe("healthCounts", () => {
  test("counts the machines that stop soon and those that record nothing", () => {
    const machines = [
      machine(),
      machine(withExpiry(iso(5))),
      machine({ token: null }),
      machine(withExpiry(iso(-2))),
      machine({ status: "RETIRED", token: null }),
    ];
    expect(healthCounts(machines, NOW)).toEqual({ expiring: 1, broken: 2 });
  });
});
