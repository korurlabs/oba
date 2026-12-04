import { describe, expect, test } from "bun:test";
import { QueryClient } from "@tanstack/react-query";
import type { UserMeResponse } from "../api";
import type { UserPreferences } from "../schema";
import { USERS_KEYS } from "./use-get-me";
import { writeUserPreferences } from "./use-update-user-preferences";

/**
 * A stand-in for `GET` and `PUT /users/me` holding one user's preferences on
 * the "server". `PUT` replaces the whole map, as the real endpoint does.
 */
function fakeServer(initial: UserPreferences) {
  let stored: UserPreferences = { ...initial };
  const puts: UserPreferences[] = [];
  let failGet = false;
  let failPut = false;
  const api = {
    getMe: async (): Promise<UserMeResponse> => {
      await Promise.resolve();
      if (failGet) {
        return { success: false, message: "down", error: { code: "X", message: "down", errorValues: {} } };
      }
      return { success: true, data: { id: "u1", userPreferences: { ...stored } } } as UserMeResponse;
    },
    updateMe: async (_token?: string, data?: { userPreferences?: UserPreferences | null }) => {
      await Promise.resolve();
      if (failPut) {
        return { success: false, message: "refused", error: { code: "X", message: "refused", errorValues: {} } };
      }
      stored = { ...(data?.userPreferences ?? {}) };
      puts.push(stored);
      return { success: true, data: { id: "u1", userPreferences: stored } } as UserMeResponse;
    },
  };
  return {
    api,
    puts,
    stored: () => stored,
    setStored: (next: UserPreferences) => {
      stored = next;
    },
    failGet: () => {
      failGet = true;
    },
    failPut: () => {
      failPut = true;
    },
  };
}

describe("writeUserPreferences", () => {
  test("builds on what the server holds, not on an older cached copy", async () => {
    const server = fakeServer({ theme: "dark", sidebar: { pinned: ["a"] } });
    const queryClient = new QueryClient();
    // This tab cached the user before another tab pinned board "b".
    queryClient.setQueryData(USERS_KEYS.me, {
      success: true,
      data: { id: "u1", userPreferences: { theme: "dark", sidebar: { pinned: ["a"] } } },
    });
    server.setStored({ theme: "dark", sidebar: { pinned: ["a", "b"] } });

    await writeUserPreferences(queryClient, "t", (current) => ({ ...current, theme: "light" }), server.api);

    expect(server.stored()).toEqual({ theme: "light", sidebar: { pinned: ["a", "b"] } });
  });

  test("two writes started together both land", async () => {
    const server = fakeServer({ theme: "dark" });
    const queryClient = new QueryClient();

    await Promise.all([
      writeUserPreferences(queryClient, "t", (current) => ({ ...current, a: 1 }), server.api),
      writeUserPreferences(queryClient, "t", (current) => ({ ...current, b: 2 }), server.api),
    ]);

    expect(server.stored()).toEqual({ theme: "dark", a: 1, b: 2 });
  });

  test("puts the saved preferences in the cached user", async () => {
    const server = fakeServer({ theme: "dark" });
    const queryClient = new QueryClient();

    await writeUserPreferences(queryClient, "t", (current) => ({ ...current, a: 1 }), server.api);

    const cached = queryClient.getQueryData<UserMeResponse>(USERS_KEYS.me);
    expect(cached?.data?.userPreferences).toEqual({ theme: "dark", a: 1 });
  });

  test("writes nothing when the read fails", async () => {
    const server = fakeServer({ theme: "dark" });
    server.failGet();

    await expect(
      writeUserPreferences(new QueryClient(), "t", () => ({}), server.api),
    ).rejects.toThrow("down");
    expect(server.puts).toHaveLength(0);
  });

  test("rejects a refused write, and the next write still runs", async () => {
    const server = fakeServer({ theme: "dark" });
    const queryClient = new QueryClient();
    server.failPut();

    await expect(
      writeUserPreferences(queryClient, "t", (current) => ({ ...current, a: 1 }), server.api),
    ).rejects.toThrow("refused");

    const healthy = fakeServer({ theme: "dark" });
    await writeUserPreferences(queryClient, "t", (current) => ({ ...current, b: 2 }), healthy.api);
    expect(healthy.stored()).toEqual({ theme: "dark", b: 2 });
  });
});
