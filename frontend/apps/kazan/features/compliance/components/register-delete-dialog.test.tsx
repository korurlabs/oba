import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";

// The dialog's content sits in a portal that a static render leaves out, so
// the dialog shows it in place; the buttons stay plain buttons.
const actualAlertDialog = { ...(await import("@/components/ui/alert-dialog")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
const button = ({ children }: { children?: ReactNode }) => (
  <button type="button">{children}</button>
);

mock.module("@/components/ui/alert-dialog", () => ({
  ...actualAlertDialog,
  AlertDialog: passthrough,
  AlertDialogContent: passthrough,
  AlertDialogHeader: passthrough,
  AlertDialogFooter: passthrough,
  AlertDialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  AlertDialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
  AlertDialogAction: button,
  AlertDialogCancel: button,
}));
afterAll(() => {
  mock.module("@/components/ui/alert-dialog", () => actualAlertDialog);
});

const { RegisterDeleteDialog } = await import("./register-delete-dialog");

function render(alternative?: { label: string; onSelect: () => void }): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <RegisterDeleteDialog
        title="Delete KAST-07?"
        description="Risks hold it: KRSK-03"
        open
        isPending={false}
        onOpenChange={() => undefined}
        onConfirm={() => undefined}
        alternative={alternative}
      />
    </NextIntlClientProvider>
  );
}

describe("RegisterDeleteDialog", () => {
  test("offers the delete by default", () => {
    const html = render();
    expect(html).toContain(`>${en.common.delete}<`);
    expect(html).toContain(`>${en.common.cancel}<`);
  });

  test("a refused delete offers the alternative in place of the delete", () => {
    const html = render({ label: en.compliance.assets.retire, onSelect: () => undefined });
    expect(html).toContain(`>${en.compliance.assets.retire}<`);
    expect(html).toContain("Risks hold it: KRSK-03");
    expect(html).not.toContain(`>${en.common.delete}<`);
  });
});
