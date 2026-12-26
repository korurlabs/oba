import { afterEach, describe, expect, mock, spyOn, test } from "bun:test";
import { failRequests, Refusal, requests } from "../__tests__/fake-api";
import { withPictures } from "../__tests__/mail-routes";
import { GlobalRegistrator } from "@happy-dom/global-registrator";
import * as nextThemes from "next-themes";
import { useSyncExternalStore } from "react";
import { changeMails, findMail } from "../__tests__/mail-store";
import { press, renderMail, restore, toasts } from "../__tests__/harness";
import type { Mail } from "../schemas";

// The test's document has no parser of its own, and the mail is read by one.
GlobalRegistrator.register();
const { DOMParser } = globalThis;
await GlobalRegistrator.unregister();
Object.assign(globalThis, { DOMParser });

// The theme the account menu or the system chooses, switched by a test.
let theme = "light";
const themeReaders = new Set<() => void>();
const actualThemes = { ...nextThemes };
mock.module("next-themes", () => ({
  ...actualThemes,
  useTheme: () => ({
    resolvedTheme: useSyncExternalStore(
      (reader) => {
        themeReaders.add(reader);
        return () => themeReaders.delete(reader);
      },
      () => theme
    ),
  }),
}));

const { MailView } = await import("./mail-view");
afterEach(async () => {
  theme = "light";
  await restore();
});

async function open(changed: Partial<Mail>) {
  const mail = findMail("atlas-sla");
  if (!mail) throw new Error("The sample mail is gone");
  changeMails([{ ...mail, ...changed }]);
  return renderMail(<MailView view="inbox" />, "?mail=atlas-sla");
}

describe("a mail with a layout", () => {
  test("is shown in a frame that runs nothing and is a stranger to the page", async () => {
    const screen = await open({ html: "<p>Laid <b>out</b></p>", text: "Plain words" });
    const [frame, ...others] = screen.byTag("iframe");
    expect(others).toEqual([]);
    expect(frame?.attribute("sandbox")).toBe("allow-popups allow-popups-to-escape-sandbox");
    expect(frame?.attribute("referrerPolicy")).toBe("no-referrer");
    expect(frame?.attribute("title")).toBe("Text of the mail");
    expect(frame?.attribute("tabIndex")).toBe("0");
    expect(frame?.attribute("srcDoc")).toContain("<body><p>Laid <b>out</b></p></body>");
    expect(screen.text()).not.toContain("Plain words");
  });

  test("gets a new frame when the theme changes, so Back still returns to the previous mail", async () => {
    const screen = await open({ html: "<p>Laid out</p>" });
    const before = screen.byTag("iframe")[0]?.attribute("srcDoc");
    const page = globalThis.document;
    const createElement = page.createElement.bind(page);
    const created: string[] = [];
    page.createElement = ((name: string) => {
      created.push(name);
      return createElement(name);
    }) as typeof page.createElement;

    await screen.act(() => {
      theme = "dark";
      themeReaders.forEach((reader) => reader());
    });

    const frames = screen.byTag("iframe");
    expect(frames).toHaveLength(1);
    expect(frames[0]?.attribute("srcDoc")).not.toBe(before);
    expect(created).toEqual(["iframe"]);
  });

  test("says that its pictures are hidden and why", async () => {
    const screen = await open({ html: "<img alt='Logo'>", hasBlockedImages: true });
    expect(screen.text()).toContain("Pictures in this mail are hidden");
    expect(requests.filter(({ params }) => "showRemoteImages" in params)).toEqual([]);
  });

  const HIDDEN = { html: "<img alt='Logo'>", hasBlockedImages: true };
  const show = async (picture: string) => {
    withPictures.set("atlas-sla", `<img alt="Logo" src="${picture}">`);
    const screen = await open(HIDDEN);
    await press(screen, "Show pictures");
    return screen;
  };

  test("shows its pictures after a press, once", async () => {
    const screen = await show("data:image/png;base64,AAAA");
    expect(screen.byTag("iframe")[0]?.attribute("srcDoc")).toContain("data:image/png;base64,AAAA");
    expect(requests.filter(({ params }) => "showRemoteImages" in params)).toHaveLength(1);
    expect(screen.text()).not.toContain("ictures");
  });

  test("says so when a picture still stands on another server, where the page may not get it", async () => {
    const screen = await show("https://tracker.example/logo.png");
    expect(screen.text()).toContain("The pictures cannot be shown.");
  });

  test("says so when the API still hides pictures after the press", async () => {
    const screen = await open(HIDDEN);
    await press(screen, "Show pictures");
    expect(screen.text()).toContain("The pictures cannot be shown.");
  });

  test("says so when the layout with its pictures is too long or unsafe to show", async () => {
    withPictures.set("atlas-sla", null);
    const screen = await open(HIDDEN);
    await press(screen, "Show pictures");
    expect(screen.byTag("iframe")[0]?.attribute("srcDoc")).toContain("<img alt='Logo'>");
    expect(screen.text()).toContain("The pictures cannot be shown.");
  });

  test("keeps the mail and the button when the pictures do not come", async () => {
    const log = spyOn(console, "error").mockImplementation(() => undefined);
    const screen = await open(HIDDEN);
    failRequests("get /mail/messages/atlas-sla", new Refusal(502));
    await press(screen, "Show pictures");
    expect(toasts.map(({ text }) => text)).toEqual(["The mail server does not answer"]);
    expect(screen.byText("Show pictures")?.disabled).toBe(false);
    log.mockRestore();
  });
});

test("a mail without a layout is shown as text on the page", async () => {
  const screen = await open({ html: null, text: "Plain <b>words</b>" });
  expect(screen.byTag("iframe")).toEqual([]);
  expect(screen.text()).toContain("Plain <b>words</b>");
  expect(screen.text()).not.toContain("Pictures in this mail");
});
