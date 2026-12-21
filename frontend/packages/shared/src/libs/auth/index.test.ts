import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { UserMeResponse } from "../../features/users/api";
import { AuthError } from "./types";

// The sign-in callback runs against stand-ins for `GET` and `POST /users/me`;
// NextAuth itself is replaced so the test can call the configured callback.
let getMeCalls: (string | undefined)[];
let syncMeCalls: (string | undefined)[];
let syncAnswer: () => Promise<UserMeResponse>;
let getMeAnswer: () => Promise<UserMeResponse>;
let calls: string[];

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualUsersApi = { ...(await import("../../features/users/api")) };
const actualNextAuth = { ...(await import("next-auth")) };

mock.module("../../features/users/api", () => ({
  ...actualUsersApi,
  usersApi: {
    ...actualUsersApi.usersApi,
    getMe: async (token?: string): Promise<UserMeResponse> => {
      getMeCalls.push(token);
      calls.push("getMe");
      return getMeAnswer();
    },
    syncMe: async (token?: string): Promise<UserMeResponse> => {
      syncMeCalls.push(token);
      calls.push("syncMe");
      return syncAnswer();
    },
  },
}));

type JwtCallback = (params: Record<string, unknown>) => Promise<Record<string, unknown>>;
let jwtCallback: JwtCallback | undefined;

mock.module("next-auth", () => ({
  default: (config: { callbacks: { jwt: JwtCallback } }) => {
    jwtCallback = config.callbacks.jwt;
    return { handlers: {}, auth: () => null, signIn: () => null, signOut: () => null, unstable_update: () => null };
  },
}));

afterAll(() => {
  mock.module("../../features/users/api", () => actualUsersApi);
  mock.module("next-auth", () => actualNextAuth);
});

await import("./index");

function signIn(): Promise<Record<string, unknown>> {
  if (!jwtCallback) throw new Error("NextAuth was not configured");
  return jwtCallback({
    token: {},
    account: {
      type: "oidc",
      access_token: "access-1",
      id_token: "id-1",
      refresh_token: "refresh-1",
      expires_at: 2_000_000_000,
    },
    user: { email: "old@sensey.io" },
    profile: { email_verified: true },
    trigger: "signIn",
  });
}

// POST /users/me answers with the user only: the backend leaves the pending
// invitations out of the sync response.
function syncedUser(overrides: Record<string, unknown> = {}): UserMeResponse {
  return {
    success: true,
    message: "ok",
    data: {
      email: "new@korur.com",
      userStatus: "ACTIVE",
      defaultOrganizationId: "org-1",
      ...overrides,
    },
  } as unknown as UserMeResponse;
}

// GET /users/me answers with the user and the invitations sent to their address.
function currentUser(overrides: Record<string, unknown> = {}): UserMeResponse {
  return {
    success: true,
    message: "ok",
    data: {
      email: "new@korur.com",
      userStatus: "ACTIVE",
      defaultOrganizationId: "org-1",
      pendingInvitations: [
        { id: "inv-1", status: "PENDING" },
        { id: "inv-2", status: "ACCEPTED" },
      ],
      ...overrides,
    },
  } as unknown as UserMeResponse;
}

const refused = {
  success: false,
  message: "Network error",
  error: { code: "FETCH_ERROR", message: "Network error", errorValues: {} },
} as UserMeResponse;

describe("jwt callback on sign-in", () => {
  beforeEach(() => {
    getMeCalls = [];
    syncMeCalls = [];
    calls = [];
    syncAnswer = async () => syncedUser();
    getMeAnswer = async () => currentUser();
  });

  test("syncs the user with POST /users/me, then reads the session with GET", async () => {
    const token = await signIn();

    expect(calls).toEqual(["syncMe", "getMe"]);
    expect(syncMeCalls).toEqual(["access-1"]);
    expect(getMeCalls).toEqual(["access-1"]);
    expect(token.email).toBe("new@korur.com");
    expect(token.defaultOrganizationId).toBe("org-1");
    expect(token.userStatus).toBe("ACTIVE");
    expect(token.error).toBeUndefined();
  });

  test("takes the pending invitation ids from GET /users/me after the sync", async () => {
    getMeAnswer = async () =>
      currentUser({
        pendingInvitations: [
          { id: "inv-to-new-address", status: "PENDING" },
          { id: "inv-declined", status: "DECLINED" },
        ],
      });

    const token = await signIn();

    expect(calls).toEqual(["syncMe", "getMe"]);
    expect(token.pendingInvitationIds).toEqual(["inv-to-new-address"]);
  });

  test("routes a user still to onboard to onboarding", async () => {
    getMeAnswer = async () => currentUser({ userStatus: "PENDING_ONBOARDING" });

    const token = await signIn();

    expect(token.error).toBe(AuthError.ONBOARDING_REQUIRED);
  });

  test("marks the session as failed and keeps the sign-in e-mail when the sync is refused", async () => {
    syncAnswer = async () => refused;

    const token = await signIn();

    expect(getMeCalls).toEqual([]);
    expect(token.error).toBe(AuthError.UNEXPECTED_ERROR);
    expect(token.email).toBe("old@sensey.io");
    expect(token.accessToken).toBe("access-1");
  });

  test("marks the session as failed when the read after the sync is refused", async () => {
    getMeAnswer = async () => refused;

    const token = await signIn();

    expect(calls).toEqual(["syncMe", "getMe"]);
    expect(token.error).toBe(AuthError.UNEXPECTED_ERROR);
    expect(token.email).toBe("old@sensey.io");
  });

  test("marks the session as failed when the read after the sync throws", async () => {
    getMeAnswer = async () => {
      throw new Error("boom");
    };

    const token = await signIn();

    expect(token.error).toBe(AuthError.UNEXPECTED_ERROR);
  });

  test("marks the session as failed when the sync throws", async () => {
    syncAnswer = async () => {
      throw new Error("boom");
    };

    const token = await signIn();

    expect(token.error).toBe(AuthError.UNEXPECTED_ERROR);
  });
});
