import { afterAll, afterEach, beforeAll, describe, expect, test } from "bun:test";
import { GlobalRegistrator } from "@happy-dom/global-registrator";
import { NextIntlClientProvider } from "next-intl";
import { act, useState } from "react";
import { createRoot, type Root } from "react-dom/client";
import en from "@/locales/en.json";

// Focus and the selectors that find the header button need a real document.
GlobalRegistrator.register();

const { Pin, Users } = await import("lucide-react");
const { ChatPaneHeader, ChatPanelButton } = await import("./chat-pane-header");
const { ChatSidePanel } = await import("./chat-side-panel");

const actGlobal = globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean };
const previousActEnvironment = actGlobal.IS_REACT_ACT_ENVIRONMENT;
let root: Root;

beforeAll(() => {
  actGlobal.IS_REACT_ACT_ENVIRONMENT = true;
});
afterEach(async () => {
  await act(async () => root.unmount());
  document.body.replaceChildren();
});
afterAll(async () => {
  actGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
  await GlobalRegistrator.unregister();
});

type Shown = "Members" | "Pins" | null;

function Pane({ initial }: { initial: Shown }) {
  const [shown, setShown] = useState<Shown>(initial);
  const toggle = (panel: Shown) => setShown(shown === panel ? null : panel);
  return (
    <>
      <ChatPaneHeader title="general" topic="Team-wide talk">
        <ChatPanelButton label="Show pins" Icon={Pin} active={shown === "Pins"} onClick={() => toggle("Pins")} />
        <ChatPanelButton
          label="Show members"
          Icon={Users}
          active={shown === "Members"}
          onClick={() => toggle("Members")}
        />
      </ChatPaneHeader>
      {shown && (
        <ChatSidePanel title={shown} onClose={() => setShown(null)}>
          <button type="button">First row</button>
        </ChatSidePanel>
      )}
    </>
  );
}

async function render(initial: Shown = null): Promise<void> {
  const container = document.body.appendChild(document.createElement("div"));
  root = createRoot(container);
  await act(async () =>
    root.render(
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <Pane initial={initial} />
      </NextIntlClientProvider>,
    ),
  );
}

const button = (name: string) =>
  [...document.querySelectorAll("button")].find((element) => (element.getAttribute("aria-label") ?? element.textContent) === name);
const panel = (name: string) => [...document.querySelectorAll("aside")].find((element) => element.getAttribute("aria-label") === name);

/** Compared here, so a failed test does not print the whole document. */
const hasFocus = (element: Element | undefined) => !!element && document.activeElement === element;

/** Presses a button as the browser does: it takes the focus, then the click. */
const press = (name: string) =>
  act(async () => {
    button(name)?.focus();
    button(name)?.click();
  });
const escapeFrom = (element: Element | undefined) =>
  act(async () => {
    element?.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true, cancelable: true }));
  });

/**
 * The sheet gives the focus back in a timer of its own, which starts only once
 * the sheet is gone. So this waits for the focus and not for a fixed time,
 * which a busy machine can use up before that timer runs.
 */
async function until(condition: () => boolean): Promise<void> {
  const deadline = Date.now() + 3000;
  while (!condition() && Date.now() < deadline) {
    await act(async () => new Promise((resolve) => setTimeout(resolve, 5)));
  }
}

const setWidth = (width: number) =>
  (window as unknown as { happyDOM: { setViewport: (size: { width: number }) => void } }).happyDOM.setViewport({ width });

describe("ChatSidePanel", () => {
  test("takes the focus when its header button opens it", async () => {
    await render();
    await press("Show pins");
    expect(hasFocus(panel("Pins"))).toBe(true);
    await press("Show members");
    expect(hasFocus(panel("Members"))).toBe(true);
  });

  test("closes on Escape and gives the focus back to its button", async () => {
    await render();
    await press("Show pins");
    await escapeFrom(button("First row"));
    expect(panel("Pins")).toBeUndefined();
    expect(hasFocus(button("Show pins"))).toBe(true);
  });

  test("lies over the messages on a phone, and gives the focus back when it closes", async () => {
    setWidth(390);
    try {
      await render();
      await press("Show pins");
      expect(document.querySelector("[role=dialog]")?.contains(document.activeElement)).toBe(true);
      await press(en.chat.thread.close);
      await until(() => hasFocus(button("Show pins")));
      expect(document.querySelector("[role=dialog]")).toBeNull();
      expect(hasFocus(button("Show pins"))).toBe(true);
    } finally {
      setWidth(1024);
    }
  });

  test("leaves the focus alone when it shows by itself", async () => {
    await render("Members");
    expect(panel("Members")).toBeDefined();
    expect(hasFocus(document.body)).toBe(true);
  });

  test("keeps a key that a menu inside it already handled", async () => {
    await render("Members");
    const row = button("First row");
    row?.addEventListener("keydown", (event) => event.preventDefault());
    await escapeFrom(row);
    expect(panel("Members")).toBeDefined();
  });
});
