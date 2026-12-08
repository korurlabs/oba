import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { MouseEvent, ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import type { PlaybookUsage } from "../lib/playbook-errors";

// The alert dialog's content sits in a portal that the stand-in DOM leaves
// out, so it renders in place; the links and the delete hook are stand-ins.
// The hook answers a delete as the test says: deleted, or refused in use.
const actualAlertDialog = { ...(await import("@/components/ui/alert-dialog")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualHooks = { ...(await import("../hooks/use-playbooks")) };

const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
interface ButtonProps {
  children?: ReactNode;
  disabled?: boolean;
  onClick?: (event: MouseEvent) => void;
}
const button = ({ children, disabled, onClick }: ButtonProps) => (
  <button disabled={disabled} onClick={onClick}>
    {children}
  </button>
);

mock.module("@/components/ui/alert-dialog", () => ({
  ...actualAlertDialog,
  AlertDialog: passthrough,
  AlertDialogContent: passthrough,
  AlertDialogHeader: passthrough,
  AlertDialogFooter: passthrough,
  AlertDialogTitle: ({ children }: { children?: ReactNode }) => <h2>{children}</h2>,
  AlertDialogDescription: ({ children }: { children?: ReactNode }) => <p>{children}</p>,
  AlertDialogAction: button,
  AlertDialogCancel: button,
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ href, children, ...rest }: { href: string; children?: ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

let refusal: PlaybookUsage | null;
let deletedIds: string[];
mock.module("../hooks/use-playbooks", () => ({
  ...actualHooks,
  useDeletePlaybook: (options?: { onRefusedInUse?: (usage: PlaybookUsage) => void }) => ({
    isPending: false,
    mutate: (playbookId: string, callbacks?: { onSuccess?: () => void }) => {
      if (refusal) {
        options?.onRefusedInUse?.(refusal);
        return;
      }
      deletedIds.push(playbookId);
      callbacks?.onSuccess?.();
    },
  }),
}));

afterAll(() => {
  mock.module("@/components/ui/alert-dialog", () => actualAlertDialog);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("../hooks/use-playbooks", () => actualHooks);
});

const { PlaybookDeleteDialog } = await import("./playbook-delete-dialog");

const t = en.playbooks;
const messages = { ...shared, ...en };
const playbook = { id: "pb-1", key: "KPBK-03", title: "Restore the database" };

let closed: boolean;
let deletedCallbacks: number;

async function render() {
  return renderLive(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      <PlaybookDeleteDialog
        playbook={playbook}
        open
        onOpenChange={(open) => {
          if (!open) closed = true;
        }}
        onDeleted={() => {
          deletedCallbacks += 1;
        }}
      />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  refusal = null;
  deletedIds = [];
  closed = false;
  deletedCallbacks = 0;
});

afterEach(cleanup);

describe("PlaybookDeleteDialog", () => {
  test("names the playbook and deletes it on confirm", async () => {
    const screen = await render();
    expect(screen.text()).toContain("Delete KPBK-03?");
    expect(screen.text()).toContain('KPBK-03 "Restore the database"');

    await screen.byText(t.delete)?.click();

    expect(deletedIds).toEqual(["pb-1"]);
    expect(closed).toBe(true);
    expect(deletedCallbacks).toBe(1);
  });

  test("a refusal in use names the ticket and vulnerability keys as links and offers no delete", async () => {
    refusal = { ticketKeys: ["OPS-12", "OPS-40"], vulnerabilityKeys: ["KVE-03"] };
    const screen = await render();

    await screen.byText(t.delete)?.click();

    expect(screen.text()).toContain(t.inUse.description.replace("{key}", "KPBK-03"));
    expect(screen.text()).toContain(t.inUse.tickets);
    expect(screen.text()).toContain(t.inUse.vulnerabilities);
    expect(screen.byAttribute("href", "/ticket/OPS-12")[0]?.text).toBe("OPS-12");
    expect(screen.byAttribute("href", "/ticket/OPS-40")[0]?.text).toBe("OPS-40");
    expect(screen.byAttribute("href", "/vulnerabilities?key=KVE-03")[0]?.text).toBe("KVE-03");
    expect(screen.byText(t.delete)).toBeNull();
    expect(closed).toBe(false);
    expect(deletedCallbacks).toBe(0);
  });

  test("a refusal by vulnerabilities only leaves the ticket list out", async () => {
    refusal = { ticketKeys: [], vulnerabilityKeys: ["KVE-03"] };
    const screen = await render();

    await screen.byText(t.delete)?.click();

    expect(screen.text()).not.toContain(t.inUse.tickets);
    expect(screen.text()).toContain(t.inUse.vulnerabilities);
  });
});
