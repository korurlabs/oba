import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";

type Preferences = Record<string, unknown>;

// The cached user and the server's copy are apart, as after a change on
// another device; a save reads the server's copy, as the real hook does.
let cached: Preferences;
let server: Preferences;
let failSave: boolean;
let errors: string[];

const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualUpdate = { ...(await import("@oba/shared/features/users/hooks/use-update-user-preferences")) };
const actualSonner = { ...(await import("sonner")) };
const actualConsoleError = console.error;

mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({ data: { data: { userPreferences: cached } } }),
}));
mock.module("@oba/shared/features/users/hooks/use-update-user-preferences", () => ({
  ...actualUpdate,
  useUpdateUserPreferences: () => ({
    mutateAsync: async (update: (current: Preferences) => Preferences) => {
      if (failSave) throw new Error("refused");
      server = update(server);
      cached = server;
    },
  }),
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: { ...actualSonner.toast, error: (message: string) => errors.push(message) },
}));
afterAll(() => {
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
  mock.module("@oba/shared/features/users/hooks/use-update-user-preferences", () => actualUpdate);
  mock.module("sonner", () => actualSonner);
});

const { useChatCollapsedSpaceGroups } = await import("./use-chat-spaces");

function Group() {
  const { collapsed, toggle } = useChatCollapsedSpaceGroups();
  return (
    <button type="button" onClick={() => void toggle("g1")}>
      {collapsed.has("g1") ? "closed" : "open"}
    </button>
  );
}

async function render(): Promise<Screen> {
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <Group />
    </NextIntlClientProvider>,
  );
  await screen.settle();
  return screen;
}

async function toggle(screen: Screen): Promise<void> {
  await screen.byTag("button")[0]?.click();
  await screen.settle();
}

beforeEach(() => {
  cached = {};
  server = {};
  failSave = false;
  errors = [];
  console.error = () => undefined;
});
afterEach(async () => {
  console.error = actualConsoleError;
  await cleanup();
});

describe("useChatCollapsedSpaceGroups", () => {
  test("shows the saved state again after a failed save, and then saves what the reader sees", async () => {
    failSave = true;
    const screen = await render();
    await toggle(screen);
    expect(screen.text()).toBe("open");
    expect(errors).toEqual([en.chat.spaces.collapseSaveError]);

    failSave = false;
    await toggle(screen);
    expect(screen.text()).toBe("closed");
    expect(server).toEqual({ chatCollapsedSpaceGroups: ["g1"] });
  });

  test("closing a group that another device already closed keeps it closed", async () => {
    server = { theme: "dark", chatCollapsedSpaceGroups: ["g1"] };
    const screen = await render();
    expect(screen.text()).toBe("open");
    await toggle(screen);

    expect(screen.text()).toBe("closed");
    expect(server).toEqual({ theme: "dark", chatCollapsedSpaceGroups: ["g1"] });
  });
});
