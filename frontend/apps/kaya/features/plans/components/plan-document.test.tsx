import { afterEach, beforeEach, describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement, RefObject } from "react";

import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import appMessages from "@/locales/en.json";

import type { LineRange } from "./line-selection";
import { PlanDocument } from "./plan-document";

afterEach(cleanup);
beforeEach(() => {
  form = null;
});

const CONTENT = [
  "# Release notes", // 1
  "", // 2
  "Intro line", // 3
  "goes on.", // 4
  "", // 5
  "1. First step", // 6
  "2. Second step", // 7
  "   continued", // 8
  "", // 9
  "Closing words.", // 10
  "",
].join("\n");

type FormArgs = {
  range: LineRange;
  quote: string;
  clear: () => void;
  textareaRef: RefObject<HTMLTextAreaElement | null>;
};

/** The arguments of the form's latest render; null while no form shows. */
let form: FormArgs | null = null;

/** The element inside the app's real English messages, as its provider gives them. */
function inMessages(node: ReactElement): ReactElement {
  return (
    <NextIntlClientProvider locale="en" messages={appMessages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

async function renderDocument(anchoredLines?: ReadonlySet<number>): Promise<Screen> {
  return renderLive(
    inMessages(
      <PlanDocument
        content={CONTENT}
        anchoredLines={anchoredLines}
        renderForm={(args: FormArgs) => {
          form = args;
          return (
            <div>
              <span>Comment form</span>
              <textarea ref={args.textareaRef} />
            </div>
          );
        }}
      />
    )
  );
}

const gutter = (screen: Screen, row: number) => {
  const [button] = screen.byAttribute("data-row", String(row));
  if (button === undefined) throw new Error(`no gutter button for row ${row}`);
  return button;
};

const pressed = (screen: Screen): string[] =>
  screen
    .byTag("button")
    .filter((button) => button.attribute("aria-pressed") === "true")
    .map((button) => button.text);

/** Whether the form shows after the text of one row and before the text of the next. */
const formBetween = (screen: Screen, before: string, after: string): boolean => {
  const text = screen.text();
  const at = text.indexOf("Comment form");
  return at > text.indexOf(before) && at < text.indexOf(after);
};

describe("PlanDocument rows", () => {
  test("each block and list item is a row numbered with its first source line", async () => {
    const screen = await renderDocument(new Set([8]));
    expect(screen.byTag("button").map((button) => button.attribute("aria-label"))).toEqual([
      "Line 1",
      "Lines 3 to 4",
      "Line 6",
      "Lines 7 to 8, has feedback",
      "Line 10",
    ]);
    expect(screen.byTag("button").map((button) => button.text)).toEqual(["1", "3", "6", "7", "10"]);
    expect(pressed(screen)).toEqual([]);
    expect(screen.text()).not.toContain("# Release notes");
    expect(screen.text()).toContain("Release notes");
    expect(screen.byTag("ol").map((list) => list.text)).toEqual([
      "First step",
      "Second step continued",
    ]);
    expect(form).toBeNull();
  });

  test("a click selects one row and opens the form below it with its source lines", async () => {
    const screen = await renderDocument();
    await gutter(screen, 2).click();
    expect(pressed(screen)).toEqual(["3"]);
    expect(form?.range).toEqual({ start: 3, end: 4 });
    expect(form?.quote).toBe("Intro line\ngoes on.");
    expect(formBetween(screen, "goes on.", "First step")).toBe(true);
  });
});

describe("PlanDocument keyboard", () => {
  test("arrows move between rows and keep the selection", async () => {
    const screen = await renderDocument();
    await gutter(screen, 2).click();
    await gutter(screen, 2).keyDown("ArrowDown");
    expect(gutter(screen, 3).focused()).toBe(true);
    expect(gutter(screen, 3).attribute("tabIndex")).toBe("0");
    expect(gutter(screen, 2).attribute("tabIndex")).toBe("-1");
    expect(pressed(screen)).toEqual(["3"]);
    await gutter(screen, 3).keyDown("ArrowUp");
    await gutter(screen, 2).keyDown("ArrowUp");
    await gutter(screen, 1).keyDown("ArrowUp");
    expect(gutter(screen, 1).focused()).toBe(true);
  });

  test("Enter opens the form on the focused row and gives it the focus; Escape clears", async () => {
    const screen = await renderDocument();
    await gutter(screen, 1).keyDown("ArrowDown");
    await gutter(screen, 2).keyDown("ArrowDown");
    expect(form).toBeNull();
    await gutter(screen, 3).keyDown("Enter");
    expect(form?.range).toEqual({ start: 6, end: 6 });
    expect(form?.quote).toBe("1. First step");
    expect(screen.byTag("textarea")[0]?.focused()).toBe(true);

    await gutter(screen, 3).keyDown("Escape");
    expect(pressed(screen)).toEqual([]);
    expect(screen.text()).not.toContain("Comment form");
  });

  test("the form's clear drops the selection and returns the focus to the gutter", async () => {
    const screen = await renderDocument();
    await gutter(screen, 4).click();
    await screen.act(() => form?.clear());
    expect(pressed(screen)).toEqual([]);
    expect(screen.text()).not.toContain("Comment form");
    expect(gutter(screen, 4).focused()).toBe(true);
  });
});

describe("PlanDocument text", () => {
  /** Markup the agent wrote renders as text and a hidden character as a visible marker, while the quote handed to the form keeps the original characters. */
  test("agent text stays text and hidden characters show as markers; the quote keeps the source", async () => {
    const screen = await renderLive(
      inMessages(
        <PlanDocument
          content={"<b>bold?</b> Approve\u200B this"}
          renderForm={(args: FormArgs) => {
            form = args;
            return null;
          }}
        />
      )
    );
    expect(screen.text()).toBe("1<b>bold?</b> Approve⟨U+200B⟩ this");
    expect(screen.byTag("b")).toEqual([]);
    await gutter(screen, 1).click();
    expect(form?.quote).toBe("<b>bold?</b> Approve\u200B this");
  });

  /** A version with only blank lines shows the empty text instead of a document without rows. */
  test("an empty version says so", async () => {
    const screen = await renderLive(
      inMessages(<PlanDocument content={"\n\n"} renderForm={() => null} />)
    );
    expect(screen.text()).toBe("This version is empty.");
  });
});
