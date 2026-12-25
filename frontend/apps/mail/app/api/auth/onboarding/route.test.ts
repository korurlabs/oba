import { afterAll, beforeEach, expect, mock, spyOn, test } from "bun:test";
import { NextRequest } from "next/server";
import { ACCOUNT_LINKS, accountOnboardingUrl, appUrl } from "@oba/shared/constants/apps";
import { AuthError } from "@oba/shared/libs/auth/types";

let session: { user?: object; error?: string; userStatus?: string } | null;
let updates: unknown[];

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualAuth = { ...(await import("@oba/shared/libs/auth")) };
const actualNavigation = { ...(await import("next/navigation")) };
mock.module("@oba/shared/libs/auth", () => ({
  ...actualAuth,
  unstable_update: async (data: unknown) => {
    updates.push(data);
    return session;
  },
}));
class Redirected extends Error {}
mock.module("next/navigation", () => ({
  ...actualNavigation,
  redirect: (url: string) => {
    throw new Redirected(url);
  },
}));
afterAll(() => {
  mock.module("@oba/shared/libs/auth", () => actualAuth);
  mock.module("next/navigation", () => actualNavigation);
});

const { GET } = await import("./route");

async function target(query = ""): Promise<string> {
  try {
    await GET(new NextRequest(`http://localhost:3022/api/auth/onboarding${query}`));
  } catch (error) {
    if (error instanceof Redirected) return error.message;
    throw error;
  }
  throw new Error("the route did not redirect");
}

beforeEach(() => {
  updates = [];
  session = { user: {}, userStatus: "ACTIVE" };
});

test("a user who has onboarded in the account app goes on to the page they asked for", async () => {
  expect(await target("?callbackUrl=%2Finbox")).toBe("/inbox");
  expect(await target()).toBe("/");
  // The empty object makes the session read the user from the API again.
  expect(updates).toEqual([{}, {}]);
});

test("a user who still has to onboard goes to the account app", async () => {
  session = { user: {}, userStatus: "PENDING_ONBOARDING" };
  expect(await target("?callbackUrl=%2Finbox")).toBe(
    accountOnboardingUrl("/api/auth/onboarding?callbackUrl=%2Finbox", appUrl("mail"))
  );
});

test.each(["/sent", "/tr/inbox?q=a%26b&mail=1", `${appUrl("mail")}/sent`])(
  "after the onboarding, account returns the user through this route to %s",
  async (page) => {
    session = { user: {}, userStatus: "PENDING_ONBOARDING" };
    const account = new URL(await target(`?callbackUrl=${encodeURIComponent(page)}`));

    // Account follows only an address that passes this check.
    const back = new URL(actualAuth.sanitizeCallbackUrl(account.searchParams.get("callbackUrl"))!);
    expect(back.origin + back.pathname).toBe(`${appUrl("mail")}/api/auth/onboarding`);

    session = { user: {}, userStatus: "ACTIVE" };
    expect(await target(back.search)).toBe(page);
    // Read from the API on both legs, so the page opens with the finished onboarding.
    expect(updates).toEqual([{}, {}]);
  }
);

test("without a usable session the user signs in", async () => {
  session = null;
  expect(await target("?callbackUrl=%2Finbox")).toBe("/api/auth/login?callbackUrl=%2Finbox");
  session = { user: {}, error: AuthError.REFRESH_TOKEN_ERROR };
  expect(await target()).toBe("/api/auth/login?callbackUrl=%2F");
});

test("when the API does not answer, the user goes to account, which does not send them back", async () => {
  const errorSpy = spyOn(console, "error").mockImplementation(() => {});
  session = { user: {}, error: AuthError.UNEXPECTED_ERROR, userStatus: "PENDING_ONBOARDING" };
  try {
    expect(await target()).toBe(ACCOUNT_LINKS.profile);
    expect(errorSpy).toHaveBeenCalledTimes(1);
  } finally {
    errorSpy.mockRestore();
  }
});

test("an address outside Oba is not followed", async () => {
  expect(await target("?callbackUrl=https%3A%2F%2Fevil.example")).toBe("/");
});
