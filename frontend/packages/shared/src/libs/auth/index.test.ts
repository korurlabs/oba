import { beforeEach, describe, expect, mock, test } from "bun:test";
import type { UserMeResponse } from "../../features/users/api";
import { AuthError } from "./types";

// The sign-in callback runs against stand-ins for `GET` and `POST /users/me`;
// NextAuth itself is replaced so the test can call the configured callback.
let getMeCalls: (string | undefined)[];
let syncMeCalls: (string | undefined)[];
let syncAnswer: () => Promise<UserMeResponse>;

const actualUsersApi = { ...(await import("../../features/users/api")) };

mock.module("../../features/users/api", () => ({
  ...actualUsersApi,
  usersApi: {
    ...actualUsersApi.usersApi,
    getMe: async (token?: string): Promise<UserMeResponse> => {
      getMeCalls.push(token);
      return { success: false, message: "not expected" } as UserMeResponse;
    },
    syncMe: async (token?: string): Promise<UserMeResponse> => {
      syncMeCalls.push(token);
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

function syncedUser(overrides: Record<string, unknown> = {}): UserMeResponse {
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

describe("jwt callback on sign-in", () => {
  beforeEach(() => {
    getMeCalls = [];
    syncMeCalls = [];
    syncAnswer = async () => syncedUser();
  });

  test("syncs an existing user with POST /users/me and never reads with GET", async () => {
    const token = await signIn();

    expect(syncMeCalls).toEqual(["access-1"]);
    expect(getMeCalls).toEqual([]);
    expect(token.email).toBe("new@korur.com");
    expect(token.defaultOrganizationId).toBe("org-1");
    expect(token.userStatus).toBe("ACTIVE");
    expect(token.pendingInvitationIds).toEqual(["inv-1"]);
    expect(token.error).toBeUndefined();
  });

  test("routes a user still to onboard to onboarding", async () => {
    syncAnswer = async () => syncedUser({ userStatus: "PENDING_ONBOARDING" });

    const token = await signIn();

    expect(token.error).toBe(AuthError.ONBOARDING_REQUIRED);
  });

  test("marks the session as failed and keeps the sign-in e-mail when the sync is refused", async () => {
    syncAnswer = async () =>
      ({
        success: false,
        message: "Network error",
        error: { code: "FETCH_ERROR", message: "Network error", errorValues: {} },
      }) as UserMeResponse;

    const token = await signIn();

    expect(token.error).toBe(AuthError.UNEXPECTED_ERROR);
    expect(token.email).toBe("old@sensey.io");
    expect(token.accessToken).toBe("access-1");
  });

  test("marks the session as failed when the sync throws", async () => {
    syncAnswer = async () => {
      throw new Error("boom");
    };

    const token = await signIn();

    expect(token.error).toBe(AuthError.UNEXPECTED_ERROR);
  });
});
