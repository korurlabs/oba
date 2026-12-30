import { describe, expect, test } from "bun:test";

import {
  TOKEN_COMMAND,
  TOKEN_LINE_START,
  agentsByUserId,
  cloudKeyAgent,
  cloudKeyAgentOptions,
  machinePermissions,
  needsAgentList,
  ownerMembership,
} from "./machine-text";

const TOKEN = { id: "t", tokenPrefix: "kyt_abcdefgh", createdAt: "x", expiresAt: "y" };

describe("machinePermissions", () => {
  test("only the machine's own user rotates", () => {
    const machine = { userId: "me", status: "ACTIVE" as const, token: TOKEN };
    expect(machinePermissions(machine, "me", false)).toEqual({
      rotate: true,
      revoke: true,
      retire: true,
    });
    expect(machinePermissions(machine, "other", true)).toEqual({
      rotate: false,
      revoke: true,
      retire: true,
    });
    expect(machinePermissions(machine, "other", false)).toEqual({
      rotate: false,
      revoke: false,
      retire: false,
    });
    expect(machinePermissions(machine, null, true).rotate).toBe(false);
  });

  test("a retired machine takes no action, and revoke needs a live token", () => {
    expect(
      machinePermissions({ userId: "me", status: "RETIRED", token: null }, "me", true)
    ).toEqual({
      rotate: false,
      revoke: false,
      retire: false,
    });
    expect(
      machinePermissions({ userId: "me", status: "ACTIVE", token: null }, "me", false).revoke
    ).toBe(false);
  });
});

describe("ownerMembership", () => {
  /** An active member needs no marker; a disabled one and a former one each get theirs. */
  test("marks a disabled member and one who is no longer a member", () => {
    expect(ownerMembership({ memberStatus: "ACTIVE" })).toBeNull();
    expect(ownerMembership({ memberStatus: "DISABLED" })).toBe("disabled");
    expect(ownerMembership({ memberStatus: null })).toBe("formerMember");
  });

  /** An API that predates the field says nothing about the owner, so no one is marked. */
  test("an answer without the membership status marks no one", () => {
    expect(ownerMembership({})).toBeNull();
    expect(ownerMembership({ memberStatus: undefined })).toBeNull();
  });
});

describe("an agent's cloud key", () => {
  const AGENT = { id: "agent", name: "Pentest agent", status: "ACTIVE" as const };
  const DISABLED = { id: "old", name: "Old agent", status: "DISABLED" as const };

  test("an admin rotates it, since the agent never mints its own key", () => {
    const key = { userId: "agent", status: "ACTIVE" as const, token: TOKEN };
    expect(machinePermissions(key, "admin", true, true)).toEqual({
      rotate: true,
      revoke: true,
      retire: true,
    });
    expect(machinePermissions(key, "member", false, true)).toEqual({
      rotate: false,
      revoke: false,
      retire: false,
    });
    expect(
      machinePermissions({ ...key, status: "RETIRED", token: null }, "admin", true, true).rotate
    ).toBe(false);
  });

  test("a person's machine is not a cloud key, so an admin still does not rotate it", () => {
    const machine = { userId: "ada", status: "ACTIVE" as const, token: TOKEN };
    expect(machinePermissions(machine, "admin", true).rotate).toBe(false);
  });

  test("is the machine of an AGENT user, named by the machine without the agent list", () => {
    const key = { userId: "agent", userDisplayName: "Pentest agent", userKind: "AGENT" as const };
    expect(cloudKeyAgent(key, agentsByUserId([]))).toEqual({ id: "agent", name: "Pentest agent" });
    expect(cloudKeyAgent({ ...key, userDisplayName: null }, agentsByUserId([]))).toEqual({
      id: "agent",
      name: "agent",
    });
  });

  test("is never the machine of a HUMAN user, even one the agent list names", () => {
    const agents = agentsByUserId([AGENT]);
    expect(cloudKeyAgent({ userId: "agent", userKind: "HUMAN" }, agents)).toBeNull();
    expect(cloudKeyAgent({ userId: "ada", userKind: "HUMAN" }, agents)).toBeNull();
  });

  test("without the user's kind, is found by the machine's user among the agents", () => {
    const agents = agentsByUserId([AGENT, DISABLED]);
    expect(cloudKeyAgent({ userId: "agent" }, agents)).toEqual(AGENT);
    expect(cloudKeyAgent({ userId: "ada" }, agents)).toBeNull();
    expect(cloudKeyAgent({ userId: "agent" }, agentsByUserId([]))).toBeNull();
  });

  test("needs the agent list only while a machine leaves out its user's kind", () => {
    expect(needsAgentList([{ userKind: "HUMAN" }, { userKind: "AGENT" }])).toBe(false);
    expect(needsAgentList([{ userKind: "HUMAN" }, {}])).toBe(true);
    expect(needsAgentList([])).toBe(false);
  });

  test("is registered only for an active agent", () => {
    expect(cloudKeyAgentOptions([AGENT, DISABLED])).toEqual([AGENT]);
  });
});

describe("machine texts", () => {
  test("names the Kagi command that reads the token from the terminal", () => {
    expect(TOKEN_COMMAND).toBe(
      "kagi secrets set --personal --path /skills/recorder --from-file /dev/stdin"
    );
    expect(TOKEN_COMMAND).not.toContain(TOKEN_LINE_START);
    expect(TOKEN_LINE_START).toBe("SKILLS_RECORDER_TOKEN=");
  });
});
