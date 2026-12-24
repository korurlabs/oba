import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { ConfirmDialog } from "@oba/ui/sky/confirm-dialog";

import { cleanup, renderLive, type Screen } from "../../../testing/live-render";

// The delete hook and the confirmation dialog are real; the API module, the
// organization, the messages and the toasts are stand-ins, and the dialog
// shell renders in place because it needs a browser. The template messages
// live in the app, so a text here is its key.
let deleted: string[];
let refuse: boolean;
let toasts: { kind: string; message: string }[];
// The server's message of a refusal that has no text of its own, which the dialog shows as sent.
const REFUSAL = "The template is used by a document";

const actualApi = { ...(await import("../api")) };
const actualOrganization = {
  ...(await import("../../organizations/hooks/use-organization-id")),
};
const actualSonner = { ...(await import("sonner")) };
const actualIntl = { ...(await import("next-intl")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;

mock.module("../api", () => ({
  ...actualApi,
  deleteDocumentTemplate: (templateId: string) => {
    deleted.push(templateId);
    return refuse ? Promise.reject(new Error(REFUSAL)) : Promise.resolve(undefined);
  },
}));
mock.module("../../organizations/hooks/use-organization-id", () => ({
  ...actualOrganization,
  useOrganizationId: () => "org-1",
}));
mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    success: (message: string) => toasts.push({ kind: "success", message }),
    error: (message: string) => toasts.push({ kind: "error", message }),
  },
}));
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: ({ open, children }: { open: boolean; children: ReactNode }) =>
    open ? <div>{children}</div> : null,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: passthrough,
}));
afterAll(() => {
  mock.module("../api", () => actualApi);
  mock.module("../../organizations/hooks/use-organization-id", () => actualOrganization);
  mock.module("next-intl", () => actualIntl);
  mock.module("sonner", () => actualSonner);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
});
afterEach(cleanup);

const { useDeleteDocumentTemplate } = await import("./use-document-templates");

function DeleteTemplate() {
  const deleteTemplate = useDeleteDocumentTemplate();
  return (
    <ConfirmDialog
      open
      title="Delete template"
      description="Delete the template?"
      confirmLabel="Delete"
      destructive
      onConfirm={() => deleteTemplate.mutateAsync("t-1")}
    />
  );
}

async function confirmDelete(): Promise<Screen> {
  const screen = await renderLive(
    <QueryClientProvider client={new QueryClient()}>
      <DeleteTemplate />
    </QueryClientProvider>
  );
  await screen.settle();
  await screen
    .byTag("button")
    .find((candidate) => candidate.text === "Delete")
    ?.click();
  await screen.settle();
  return screen;
}

beforeEach(() => {
  deleted = [];
  refuse = false;
  toasts = [];
});

describe("useDeleteDocumentTemplate", () => {
  test("a deleted template is announced with a toast", async () => {
    await confirmDelete();

    expect(deleted).toEqual(["t-1"]);
    expect(toasts).toEqual([{ kind: "success", message: "toast.deleted" }]);
  });

  test("a refusal is shown in the dialog that asked, and not as a toast", async () => {
    refuse = true;
    const screen = await confirmDelete();

    expect(deleted).toEqual(["t-1"]);
    expect(screen.text()).toContain(REFUSAL);
    expect(toasts).toEqual([]);
  });
});
