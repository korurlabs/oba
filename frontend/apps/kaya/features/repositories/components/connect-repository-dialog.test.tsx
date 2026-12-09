import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";

// Radix renders a dialog's content in a portal, which a server render skips; the
// dialog parts are replaced by plain wrappers so the form is in the markup. The
// mutation hook is replaced to set the pending state.
let pending = false;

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
// A loaded, empty pack list: the form renders without an identity provider.
mock.module("../hooks/use-repository-packs", () => ({
  ...actualPackHooks,
  usePackList: () => ({ data: { data: [] }, error: null, refetch: () => undefined }),
}));
afterAll(() => {
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("../hooks/use-repositories", () => actualHooks);
  mock.module("../hooks/use-repository-packs", () => actualPackHooks);
});

const { ConnectRepositoryDialog } = await import("./connect-repository-dialog");

const render = (open: boolean, isPending = false) => {
  pending = isPending;
  return renderToStaticMarkup(
    <ConnectRepositoryDialog open={open} onOpenChange={() => undefined} />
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
    expect(html).not.toContain("oba kaya sync");
  });

  test("while the request runs both buttons are disabled", () => {
    const html = render(true, true);
    expect(html).toMatch(/<button[^>]*disabled=""[^>]*>Cancel<\/button>/);
    expect(html).toMatch(/<button[^>]*disabled=""[^>]*>Connect<\/button>/);
  });
});
