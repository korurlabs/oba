import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import { USERS_KEYS } from "@oba/shared/features/users/hooks/use-get-me";

// The save goes through a stand-in for `PUT /users/me`, the theme provider
// and the toast are recorded; the hook, the query cache and the messages are
// real.
let sent: Record<string, unknown>[];
let serverPreferences: Record<string, unknown>;
let answer: () => Promise<{ success: boolean }>;
let pending: boolean;
let resolvedTheme: string | undefined;
let applied: string[];
let toasts: string[];

const actualUpdatePreferences = {
  ...(await import("@oba/shared/features/users/hooks/use-update-user-preferences")),
};
const actualThemes = { ...(await import("next-themes")) };
const actualSonner = { ...(await import("sonner")) };

// The update is applied to the preferences the test says the server holds.
mock.module("@oba/shared/features/users/hooks/use-update-user-preferences", () => ({
  ...actualUpdatePreferences,
  useUpdateUserPreferences: () => ({
    isPending: pending,
    mutateAsync: (update: (current: Record<string, unknown>) => Record<string, unknown>) => {
      sent.push(update({ ...serverPreferences }));
      return answer();
    },
  }),
}));
mock.module("next-themes", () => ({
  ...actualThemes,
  useTheme: () => ({ resolvedTheme, setTheme: (theme: string) => applied.push(theme) }),
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: { ...actualSonner.toast, error: (message: string) => toasts.push(message) },
}));
afterAll(() => {
  mock.module(
    "@oba/shared/features/users/hooks/use-update-user-preferences",
    () => actualUpdatePreferences,
  );
  mock.module("next-themes", () => actualThemes);
  mock.module("sonner", () => actualSonner);
});

const { useDarkMode } = await import("./use-dark-mode");

/** Renders once to obtain the hook's state, with the server holding the given preferences. */
function darkModeWith(userPreferences: Record<string, unknown>) {
  serverPreferences = userPreferences;
  const queryClient = new QueryClient();
  queryClient.setQueryData(USERS_KEYS.me, { success: true, data: { userPreferences } });
  let result: ReturnType<typeof useDarkMode> | undefined;
  function Probe() {
    result = useDarkMode();
    return null;
  }
  renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <Probe />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
  if (!result) throw new Error("the probe did not render");
  return result;
}

beforeEach(() => {
  sent = [];
  applied = [];
  toasts = [];
  pending = false;
  resolvedTheme = "light";
  answer = async () => ({ success: true });
});

describe("useDarkMode", () => {
  test("is on only while the dark theme is in use", () => {
    expect(darkModeWith({}).isDark).toBe(false);
    resolvedTheme = "dark";
    expect(darkModeWith({}).isDark).toBe(true);
    // The theme is known only in the browser, so the switch starts off.
    resolvedTheme = undefined;
    expect(darkModeWith({}).isDark).toBe(false);
  });

  test("saves the Oba-wide theme over the other preferences, then applies it", async () => {
    await darkModeWith({ theme: "system", kazan: { boards: {} } }).onChange(true);
    expect(sent).toEqual([{ theme: "dark", kazan: { boards: {} } }]);
    expect(applied).toEqual(["dark"]);

    await darkModeWith({ theme: "dark" }).onChange(false);
    expect(sent.at(-1)).toEqual({ theme: "light" });
    expect(applied.at(-1)).toBe("light");
    expect(toasts).toEqual([]);
  });

  test("keeps the current theme and says so when the save fails", async () => {
    answer = async () => {
      throw new Error("PUT /users/me was rejected");
    };
    const originalError = console.error;
    console.error = () => undefined;
    try {
      await darkModeWith({}).onChange(true);
    } finally {
      console.error = originalError;
    }
    expect(applied).toEqual([]);
    expect(toasts).toEqual([en.common.themeSaveError]);
  });

  test("ignores a change while one is saving", async () => {
    pending = true;
    await darkModeWith({}).onChange(true);
    expect(sent).toEqual([]);
    expect(applied).toEqual([]);
  });
});
