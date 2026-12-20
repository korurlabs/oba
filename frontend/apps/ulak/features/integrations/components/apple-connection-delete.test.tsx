import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";
import en from "@/locales/en.json";
import type { ReactNode } from "react";
import type { AppleConnection } from "../schemas";

// The messages are real; the delete hook is a recorder, so each render shows
// one state of the section. The dialog renders its content whether open or
// not, marked with its open state, and each button's props are kept, so the
// test reads the confirmation and presses its delete button. The refusal while
// Macs are enrolled is shown by the hook, covered in the hook tests.
type ButtonProps = { children?: ReactNode; variant?: string; onClick?: () => void };

let deleting: boolean;
const deleted: string[] = [];
const buttons: ButtonProps[] = [];

const actualHooks = { ...(await import("../hooks/use-apple-connections")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualButton = { ...(await import("@oba/ui/sky/button")) };

const passThrough = ({ children }: { children?: ReactNode }) => <>{children}</>;

mock.module("../hooks/use-apple-connections", () => ({
  ...actualHooks,
  useDeleteAppleConnection: () => ({
    isPending: deleting,
    mutate: (connectionId: string) => deleted.push(connectionId),
  }),
}));
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: ({ open, children }: { open: boolean; children?: ReactNode }) => (
    <div data-dialog-open={String(open)}>{children}</div>
  ),
  DialogClose: passThrough,
  DialogContent: passThrough,
  DialogDescription: passThrough,
  DialogFooter: passThrough,
  DialogHeader: passThrough,
  DialogTitle: passThrough,
}));
mock.module("@oba/ui/sky/button", () => ({
  ...actualButton,
  Button: (props: ButtonProps & { disabled?: boolean }) => {
    buttons.push(props);
    return <button disabled={props.disabled}>{props.children}</button>;
  },
}));

afterAll(() => {
  mock.module("../hooks/use-apple-connections", () => actualHooks);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("@oba/ui/sky/button", () => actualButton);
});

const { AppleConnectionDelete } = await import("./apple-connection-delete");

const texts = en.integrations.apple.delete;

const connection = { id: "c0a80101-0000-4000-8000-000000000001" } as AppleConnection;

function render(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <AppleConnectionDelete organizationId="org-1" connection={connection} />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  deleting = false;
  deleted.length = 0;
  buttons.length = 0;
});

describe("AppleConnectionDelete", () => {
  test("offers delete behind a confirmation that starts closed", () => {
    const html = render();

    expect(html).toContain(texts.title);
    expect(html).toContain(texts.description);
    expect(html).toContain(texts.delete);
    expect(html).toContain('data-dialog-open="false"');
    expect(html).toContain(texts.confirmTitle);
    expect(html).toContain(texts.confirmDescription);
    expect(html).toContain(texts.cancel);
    expect(deleted).toEqual([]);
  });

  test("the confirmation's delete button deletes this connection", () => {
    render();
    const confirm = buttons.filter((button) => button.variant === "destructive").at(-1);

    confirm?.onClick?.();

    expect(deleted).toEqual([connection.id]);
  });

  test("a running delete says so and blocks a second one", () => {
    deleting = true;
    const html = render();

    expect(html).toContain(texts.deleting);
    expect(html).toMatch(/<button[^>]*disabled=""/);
  });
});
