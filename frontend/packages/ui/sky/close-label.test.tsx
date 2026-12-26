import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";

// A static render draws no portal at all, so the portal is swapped for one that
// renders in place; the dialog and sheet content around the close button are real.
// A copy, not the namespace: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mock back for the files that run later.
const actualRadix = { ...(await import("radix-ui")) };
mock.module("radix-ui", () => ({
  ...actualRadix,
  Dialog: {
    ...actualRadix.Dialog,
    Portal: ({ children }: { children: ReactNode }) => <>{children}</>,
  },
}));
afterAll(() => {
  mock.module("radix-ui", () => actualRadix);
});

const { Dialog, DialogContent, DialogTitle } = await import("./dialog");
const { Sheet, SheetContent, SheetTitle } = await import("./sheet");
const { SkyLabelsProvider } = await import("./labels");

function dialog(closeLabel?: string): ReactNode {
  return (
    <Dialog open>
      <DialogContent aria-describedby={undefined} closeLabel={closeLabel}>
        <DialogTitle>Rename the folder</DialogTitle>
      </DialogContent>
    </Dialog>
  );
}

function sheet(closeLabel?: string): ReactNode {
  return (
    <Sheet open>
      <SheetContent aria-describedby={undefined} closeLabel={closeLabel}>
        <SheetTitle>Connect Azure</SheetTitle>
      </SheetContent>
    </Sheet>
  );
}

function inDutch(node: ReactNode): string {
  return renderToStaticMarkup(
    <SkyLabelsProvider
      labels={{
        close: "Sluiten",
        toggleMenu: "Menu tonen of verbergen",
        menu: "Menu",
        menuDescription: "De pagina's en onderdelen van de app",
        resizeMenu: "Zijbalk vergroten of verkleinen",
        collapse: "Inklappen",
        collapseMenu: "Menu inklappen",
        expandMenu: "Menu uitklappen",
      }}
    >
      {node}
    </SkyLabelsProvider>
  );
}

describe.each([
  ["DialogContent", dialog],
  ["SheetContent", sheet],
])("%s close button", (_name, render) => {
  test("is named in the language the app supplies", () => {
    const html = inDutch(render());
    expect(html).toContain('<span class="sr-only">Sluiten</span>');
    expect(html).not.toContain(">Close<");
  });

  test("takes a caller's own label over the app's", () => {
    const html = inDutch(render("Venster sluiten"));
    expect(html).toContain('<span class="sr-only">Venster sluiten</span>');
    expect(html).not.toContain(">Sluiten<");
  });

  test("falls back to English in an app that supplies no labels", () => {
    expect(renderToStaticMarkup(render())).toContain('<span class="sr-only">Close</span>');
  });
});
