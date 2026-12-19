import { afterAll, afterEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactNode } from "react";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";

// The dialog primitives are plain elements here, as the test DOM has no
// portal target; the dialog's own text and buttons are real.
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const Plain = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: ({ open, children }: { open: boolean; children?: ReactNode }) =>
    open ? <div>{children}</div> : null,
  DialogContent: Plain,
  DialogHeader: Plain,
  DialogFooter: Plain,
  DialogTitle: Plain,
  DialogDescription: Plain,
}));

afterAll(() => {
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
});

const { MoveSpaceDialog } = await import("./move-space-dialog");

afterEach(cleanup);

async function show(events: string[]) {
  return renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <MoveSpaceDialog
        open
        onOpenChange={(open) => events.push(`open ${open}`)}
        space="ISMS"
        target="Technology"
        onConfirm={() => events.push("confirm")}
      />
    </NextIntlClientProvider>
  );
}

describe("MoveSpaceDialog", () => {
  test("says the space becomes a page and its access joins the target's space", async () => {
    const screen = await show([]);
    expect(screen.text()).toContain(
      en.sidebar.moveSpaceDialog.description
        .replace("{space}", "ISMS")
        .replaceAll("{target}", "Technology")
    );
  });

  test("moves only on confirm, and cancel closes without a move", async () => {
    const events: string[] = [];
    const screen = await show(events);
    await screen.byText(en.sidebar.moveSpaceDialog.cancel)?.click();
    expect(events).toEqual(["open false"]);
    await screen.byText(en.sidebar.moveSpaceDialog.confirm)?.click();
    expect(events).toEqual(["open false", "confirm"]);
  });
});
