import { afterAll, afterEach, beforeAll, describe, expect, test } from "bun:test";
import { GlobalRegistrator } from "@happy-dom/global-registrator";
import { act, useState } from "react";
import { createRoot, type Root } from "react-dom/client";

// Focus needs a real document.
GlobalRegistrator.register();

const { Sheet, SheetContent, SheetTitle } = await import("@oba/ui/components/sheet");
const { useSheetFocusReturn } = await import("./use-sheet-focus-return");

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

/** A thread card that opens a sheet, below a header with a panel button. */
function Pane() {
  const [open, setOpen] = useState(false);
  const [cardShown, setCardShown] = useState(true);
  const { rememberOpener, returnFocus } = useSheetFocusReturn();
  return (
    <>
      <button data-chat-panel-button="">Show threads</button>
      {cardShown && <button onClick={() => setOpen(true)}>Open thread</button>}
      {open && (
        <Sheet open>
          <SheetContent aria-describedby={undefined} onOpenAutoFocus={rememberOpener} onCloseAutoFocus={returnFocus}>
            <SheetTitle>Thread</SheetTitle>
            <button onClick={() => setCardShown(false)}>Remove the card</button>
            <button onClick={() => setOpen(false)}>Close thread</button>
          </SheetContent>
        </Sheet>
      )}
    </>
  );
}

const button = (name: string) => [...document.querySelectorAll("button")].find((element) => element.textContent === name);
/** The element is compared, not its text: the body can hold the same text. */
const hasFocus = (name: string) => !!button(name) && document.activeElement === button(name);
const sheetHasFocus = () => !!document.querySelector("[role=dialog]")?.contains(document.activeElement);
const press = (name: string) =>
  act(async () => {
    button(name)?.focus();
    button(name)?.click();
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

async function openThread(): Promise<void> {
  root = createRoot(document.body.appendChild(document.createElement("div")));
  await act(async () => root.render(<Pane />));
  await press("Open thread");
  await until(sheetHasFocus);
  expect(sheetHasFocus()).toBe(true);
}

describe("useSheetFocusReturn", () => {
  test("gives the focus back to what opened the sheet", async () => {
    await openThread();
    await press("Close thread");
    await until(() => hasFocus("Open thread"));
    expect(hasFocus("Open thread")).toBe(true);
  });

  test("gives it to the header when what opened the sheet is gone", async () => {
    await openThread();
    await press("Remove the card");
    await press("Close thread");
    await until(() => hasFocus("Show threads"));
    expect(hasFocus("Show threads")).toBe(true);
  });
});
