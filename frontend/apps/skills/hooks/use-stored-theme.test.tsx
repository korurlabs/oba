import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";

import { cleanup, renderLive } from "@oba/shared/testing/live-render";

// The current user is a fixed value and the theme provider a recorder; the
// hook itself is real.
let userTheme: unknown;
let applied: string[];

const actualGetMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualThemes = { ...(await import("next-themes")) };

mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualGetMe,
  useGetMe: () => ({
    data:
      userTheme === undefined
        ? undefined
        : { success: true, data: { userPreferences: { theme: userTheme } } },
  }),
}));
mock.module("next-themes", () => ({
  ...actualThemes,
  useTheme: () => ({ setTheme: (theme: string) => applied.push(theme) }),
}));
afterAll(() => {
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualGetMe);
  mock.module("next-themes", () => actualThemes);
});

const { storedTheme, useStoredTheme } = await import("./use-stored-theme");

function Probe() {
  useStoredTheme();
  return null;
}

beforeEach(() => {
  userTheme = undefined;
  applied = [];
});

afterEach(async () => {
  await cleanup();
});

describe("useStoredTheme", () => {
  test("applies the theme stored in the user's preferences", async () => {
    userTheme = "dark";
    await renderLive(<Probe />);
    expect(applied).toEqual(["dark"]);
  });

  test("applies nothing until the user is loaded", async () => {
    await renderLive(<Probe />);
    expect(applied).toEqual([]);
  });

  test("applies a stored theme that changes, once per change", async () => {
    userTheme = "light";
    const screen = await renderLive(<Probe />);
    await screen.rerender(<Probe />);
    userTheme = "system";
    await screen.rerender(<Probe />);
    expect(applied).toEqual(["light", "system"]);
  });

  test("ignores a stored value the theme provider does not know", async () => {
    userTheme = "blue";
    await renderLive(<Probe />);
    expect(applied).toEqual([]);
  });
});

describe("storedTheme", () => {
  test("keeps light, dark and system, trimmed", () => {
    expect(storedTheme("light")).toBe("light");
    expect(storedTheme(" dark ")).toBe("dark");
    expect(storedTheme("system")).toBe("system");
  });

  test("is null for a missing, unknown or non-text value", () => {
    expect(storedTheme(undefined)).toBeNull();
    expect(storedTheme("blue")).toBeNull();
    expect(storedTheme(1)).toBeNull();
  });
});
