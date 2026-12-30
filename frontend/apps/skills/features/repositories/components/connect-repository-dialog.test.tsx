import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement, ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

// Radix renders a dialog's content in a portal, which a server render skips; the
// dialog parts are replaced by plain wrappers so the form is in the markup. The
// mutation hook is replaced to set the pending state.
let pending = false;
type PackList = { data?: { data: unknown[] }; error: unknown };
let packList: PackList = { data: { data: [] }, error: null };

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualHooks = { ...(await import("../hooks/use-repositories")) };
const actualPackHooks = { ...(await import("../hooks/use-repository-packs")) };
const passThrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: ({ open, children }: { open: boolean; children?: ReactNode }) =>
    open ? <div data-testid="dialog">{children}</div> : null,
  DialogContent: passThrough,
  DialogHeader: passThrough,
  DialogFooter: passThrough,
  DialogTitle: ({ children }: { children?: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children?: ReactNode }) => <p>{children}</p>,
}));
mock.module("../hooks/use-repositories", () => ({
  ...actualHooks,
  useCreateRepository: () => ({ isPending: pending, mutate: () => undefined }),
}));
// The pack list the test sets: the form renders without an identity provider.
mock.module("../hooks/use-repository-packs", () => ({
  ...actualPackHooks,
  useOrganizationPacksForPicker: () => ({ ...packList, refetch: () => undefined }),
}));
afterAll(() => {
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("../hooks/use-repositories", () => actualHooks);
  mock.module("../hooks/use-repository-packs", () => actualPackHooks);
});

const { ConnectRepositoryDialog } = await import("./connect-repository-dialog");

const messages = { ...sharedMessages, ...appMessages };

/** The node inside the app's real English messages, as its provider gives them. */
function intl(node: ReactElement): ReactElement {
  return (
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

const pack = (name: string, required: boolean) => ({
  id: `id-${name}`,
  name,
  required,
  mountPaths: [],
  createdAt: "2026-01-01T00:00:00Z",
});

const render = (open: boolean, isPending = false, list?: PackList) => {
  pending = isPending;
  packList = list ?? { data: { data: [] }, error: null };
  return renderToStaticMarkup(
    intl(<ConnectRepositoryDialog open={open} onOpenChange={() => undefined} />)
  );
};

describe("ConnectRepositoryDialog", () => {
  test("a closed dialog renders nothing", () => {
    expect(render(false)).toBe("");
  });

  test("an open dialog asks for the remote and an optional name", () => {
    const html = render(true);
    expect(html).toContain("Connect a repository");
    expect(html).toContain("Remote");
    expect(html).toContain("An HTTPS or SSH git remote, such as git@github.com:owner/name.git.");
    expect(html).toContain('placeholder="https://github.com/owner/name"');
    expect(html).toContain("Name");
    expect(html).toContain("Leave empty to use the last part of the remote.");
    expect(html).toContain(">Connect</button>");
    expect(html).toContain(">Cancel</button>");
  });

  test("it shows no refusal and no release before a submit", () => {
    const html = render(true);
    expect(html).not.toContain('role="alert"');
    expect(html).not.toContain('role="status"');
    expect(html).not.toContain("oba skills sync");
  });

  test("while the request runs both buttons are disabled", () => {
    const html = render(true, true);
    expect(html).toMatch(/<button[^>]*disabled=""[^>]*>Cancel<\/button>/);
    expect(html).toMatch(/<button[^>]*disabled=""[^>]*>Connect<\/button>/);
  });

  test("it names the required packs and offers to add a pack of its own", () => {
    const html = render(true, false, {
      data: { data: [pack("acme", true), pack("korur", false), pack("base", true)] },
      error: null,
    });
    expect(html).toContain("Every repository receives:");
    expect(html).toContain("acme, base");
    expect(html).toContain("The repository uses no pack of its own.");
    expect(html).toContain("Add pack");
    expect(html).toMatch(/<button[^>]*>Connect<\/button>/);
    expect(html).not.toMatch(/<button[^>]*disabled=""[^>]*>Connect<\/button>/);
  });

  test("it says no pack is required when the list has none required", () => {
    const html = render(true, false, { data: { data: [pack("korur", false)] }, error: null });
    expect(html).toContain("No pack is required.");
  });

  test("while the pack list loads it shows the loading state and disables Connect", () => {
    const html = render(true, false, { data: undefined, error: null });
    expect(html).toContain("Loading the packs");
    expect(html).not.toContain("Add pack");
    expect(html).toMatch(/<button[^>]*disabled=""[^>]*>Connect<\/button>/);
  });

  test("when the pack list fails it shows the error with a retry and disables Connect", () => {
    const html = render(true, false, { data: undefined, error: new Error("boom") });
    expect(html).toContain("Could not load the packs");
    expect(html).not.toContain("Add pack");
    expect(html).toMatch(/<button[^>]*disabled=""[^>]*>Connect<\/button>/);
  });

  test("it describes the required and chosen packs", () => {
    expect(render(true)).toContain(
      "The Skills app delivers the organization&#x27;s required packs and the packs you choose."
    );
  });
});
