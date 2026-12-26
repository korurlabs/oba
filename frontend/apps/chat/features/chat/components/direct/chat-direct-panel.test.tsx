import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import { chatDirectPanel } from "../../lib/chat-direct-panel";

// The dialog is a stand-in that shows its content only while it is open; the
// views in it load their own data, so each is replaced by its name.
const actualRouter = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualSidebar = { ...(await import("@oba/ui/sky/sidebar")) };
const actualInbox = { ...(await import("./chat-direct-inbox")) };
const actualPicker = { ...(await import("./chat-direct-people-picker")) };

let pushed: string[];
let mobileMenu: boolean[];
const router = { push: (path: string) => pushed.push(path) };
const setOpenMobile = (open: boolean) => mobileMenu.push(open);

mock.module("@oba/shared/libs/i18n/navigation", () => ({ ...actualRouter, useRouter: () => router }));
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: ({ open, children }: { open: boolean; children: ReactNode }) => (open ? <div>{children}</div> : null),
  DialogContent: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogTitle: () => null,
}));
mock.module("@oba/ui/sky/sidebar", () => ({ ...actualSidebar, useSidebar: () => ({ setOpenMobile }) }));
mock.module("./chat-direct-inbox", () => ({ ...actualInbox, ChatDirectInbox: () => <p>inbox</p> }));
mock.module("./chat-direct-people-picker", () => ({
  ...actualPicker,
  ChatDirectPeoplePicker: ({ mode }: { mode: { kind: string } }) => <p>{mode.kind}</p>,
}));
afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualRouter);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("@oba/ui/sky/sidebar", () => actualSidebar);
  mock.module("./chat-direct-inbox", () => actualInbox);
  mock.module("./chat-direct-people-picker", () => actualPicker);
});
beforeEach(() => {
  pushed = [];
  mobileMenu = [];
  chatDirectPanel.reset();
});
afterEach(cleanup);

const { ChatDirectPanel } = await import("./chat-direct-panel");

const render = (): Promise<Screen> =>
  renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ChatDirectPanel />
    </NextIntlClientProvider>,
  );

describe("ChatDirectPanel", () => {
  test("opens a conversation on its own page, without the dialog and with the phone menu closed", async () => {
    const screen = await render();
    await screen.act(() => chatDirectPanel.show({ kind: "conversation", id: "d-1" }));
    expect(pushed).toEqual(["/direct/d-1"]);
    expect(mobileMenu).toEqual([false]);
    expect(screen.text()).toBe("");
  });

  test("opens a found message at that message, each time it is chosen", async () => {
    const screen = await render();
    const choose = () => screen.act(() => chatDirectPanel.show({ kind: "conversation", id: "d-1", messageId: "m-1" }));
    await choose();
    await choose();
    expect(pushed).toEqual(["/direct/d-1?jump=m-1", "/direct/d-1?jump=m-1"]);
    expect(screen.text()).toBe("");
  });

  test("shows the search and a new message in the dialog and stays on the page", async () => {
    const screen = await render();
    await screen.act(() => chatDirectPanel.inbox());
    expect(screen.text()).toBe("inbox");
    await screen.act(() => chatDirectPanel.show({ kind: "new" }));
    expect(screen.text()).toBe("new");
    expect(pushed).toEqual([]);
  });
});
