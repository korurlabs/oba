import { afterAll, expect, test } from "bun:test";
import type { Session } from "next-auth";
import { recoverSessionAfterUnauthorized, registerSessionRefresher } from "./session-recovery";

afterAll(() => registerSessionRefresher(null));

test("a renewed token that stays on the server lets the refused request be sent again", async () => {
  registerSessionRefresher(async () => ({ user: {}, tokenOnServer: true }) as unknown as Session);
  expect(await recoverSessionAfterUnauthorized()).toBe("refreshed");
});
