import { afterEach, describe, expect, test } from "bun:test";
import type { Session } from "next-auth";
import { forgetSessionReadInFlight, getClientSession } from "./client-session";

const session = (organizationId: string): Session =>
  ({
    expires: "2099-01-01T00:00:00.000Z",
    accessToken: "token",
    user: { defaultOrganizationId: organizationId },
  }) as unknown as Session;

/** A session read that resolves when the test says so, counting how often it starts. */
function controlledRead() {
  let calls = 0;
  const pending: ((value: Session | null) => void)[] = [];
  const read = () => {
    calls += 1;
    return new Promise<Session | null>((resolve) => pending.push(resolve));
  };
  return {
    read,
    calls: () => calls,
    resolve: (index: number, value: Session | null) => pending[index]!(value),
  };
}

afterEach(() => forgetSessionReadInFlight());

describe("getClientSession", () => {
  test("calls made while a read is under way share it", async () => {
    const reads = controlledRead();
    const all = Promise.all([
      getClientSession(reads.read),
      getClientSession(reads.read),
      getClientSession(reads.read),
    ]);
    expect(reads.calls()).toBe(1);
    reads.resolve(0, session("org-a"));
    const results = await all;
    expect(results.map((s) => s?.user?.defaultOrganizationId)).toEqual(["org-a", "org-a", "org-a"]);
  });

  test("a call after the read ended reads the session afresh", async () => {
    const reads = controlledRead();
    const first = getClientSession(reads.read);
    reads.resolve(0, session("org-a"));
    await first;

    const second = getClientSession(reads.read);
    expect(reads.calls()).toBe(2);
    reads.resolve(1, session("org-b"));
    expect((await second)?.user?.defaultOrganizationId).toBe("org-b");
  });

  test("a call after a session change does not share the read from before it", async () => {
    const reads = controlledRead();
    const before = getClientSession(reads.read);
    // What the broadcast channel listener does on next-auth's "session" message.
    forgetSessionReadInFlight();
    const after = getClientSession(reads.read);
    expect(reads.calls()).toBe(2);

    reads.resolve(1, session("org-b"));
    reads.resolve(0, session("org-a"));
    expect((await after)?.user?.defaultOrganizationId).toBe("org-b");
    expect((await before)?.user?.defaultOrganizationId).toBe("org-a");
  });

  test("the old read ending does not clear a newer one", async () => {
    const reads = controlledRead();
    const before = getClientSession(reads.read);
    forgetSessionReadInFlight();
    const after = getClientSession(reads.read);
    reads.resolve(0, session("org-a"));
    await before;
    // Still shared: the newer read is under way.
    const joined = getClientSession(reads.read);
    expect(reads.calls()).toBe(2);
    reads.resolve(1, session("org-b"));
    expect((await joined)?.user?.defaultOrganizationId).toBe("org-b");
    await after;
  });

  test("a failed read fails every call that shared it, and the next call retries", async () => {
    let calls = 0;
    const failing = () => {
      calls += 1;
      return Promise.reject(new Error("offline"));
    };
    const results = await Promise.allSettled([
      getClientSession(failing),
      getClientSession(failing),
    ]);
    expect(results.map((r) => r.status)).toEqual(["rejected", "rejected"]);
    expect(calls).toBe(1);
    await getClientSession(failing).catch(() => undefined);
    expect(calls).toBe(2);
  });
});
