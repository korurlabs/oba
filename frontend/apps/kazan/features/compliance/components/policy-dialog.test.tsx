import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import type { PolicyDetailResponse } from "../schemas";
import { makePolicyDetail, makePolicyRow } from "../testing/make-policy";

// The dialog's content sits in a portal that a static render leaves out, so
// the dialog shows it in place; the save hooks, the detail read, the control
// list and the members are replaced. The form body is real.
const actualDialog = { ...(await import("@/components/ui/dialog")) };
const actualPolicies = { ...(await import("../hooks/use-policies")) };
const actualControls = { ...(await import("../hooks/use-controls")) };
const actualMembers = { ...(await import("@/features/users/hooks/use-organization-members")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
const idleMutation = () => ({ isPending: false, mutate: () => undefined });

mock.module("@/components/ui/dialog", () => ({
  ...actualDialog,
  Dialog: passthrough,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
}));
// The policy the detail read answers with; null makes the read fail.
let detail: PolicyDetailResponse | null = null;
mock.module("../hooks/use-policies", () => ({
  ...actualPolicies,
  useCreatePolicy: idleMutation,
  useUpdatePolicy: idleMutation,
  usePolicyDetail: () => ({
    data: detail ? { success: true, message: "ok", data: detail } : undefined,
    isPending: false,
    isError: detail === null,
    isFetching: false,
    refetch: () => undefined,
  }),
}));
mock.module("../hooks/use-controls", () => ({
  ...actualControls,
  useControls: () => ({
    data: { data: [{ id: "c-2", key: "KCTL-02", name: "Backups" }] },
    isPending: false,
    isError: false,
    isFetching: false,
    refetch: () => undefined,
  }),
}));
// The members the owner picker offers: one active person, unless the list fails.
let membersFail = false;
const member = {
  id: "m-1",
  userId: "7c1e5a2b-3d4f-4a6b-9c8d-2e1f0a9b8c7d",
  email: "grace@example.com",
  firstName: "Grace",
  lastName: "Hopper",
  role: "MEMBER",
  status: "ACTIVE",
  positions: ["CTO"],
};
mock.module("@/features/users/hooks/use-organization-members", () => ({
  ...actualMembers,
  useOrganizationMembers: () => ({
    data: membersFail ? undefined : { success: true, message: "ok", data: [member] },
    isPending: false,
    isError: membersFail,
    isFetching: false,
    refetch: () => undefined,
  }),
}));
afterAll(() => {
  mock.module("@/components/ui/dialog", () => actualDialog);
  mock.module("../hooks/use-policies", () => actualPolicies);
  mock.module("../hooks/use-controls", () => actualControls);
  mock.module("@/features/users/hooks/use-organization-members", () => actualMembers);
});

const { PolicyDialog } = await import("./policy-dialog");

const t = en.compliance.policies;
const messages = { ...shared, ...en };

function render(editing: boolean, loaded: PolicyDetailResponse | null): string {
  detail = loaded;
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      <PolicyDialog
        policy={editing ? makePolicyRow() : undefined}
        open
        onOpenChange={() => undefined}
      />
    </NextIntlClientProvider>
  );
}

describe("PolicyDialog", () => {
  test("a new policy shows every field with the defaults and a save that waits for valid input", () => {
    const html = render(false, null);
    expect(html).toContain(t.add);
    for (const label of [t.fields.title, t.fields.owner, t.fields.body, t.fields.controls]) {
      expect(html).toContain(label);
    }
    // The owner is picked from the members, with no default and no role text.
    expect(html).toContain(t.fields.ownerHint);
    expect(html).toContain(t.fields.ownerPlaceholder);
    expect(html).not.toContain("ownerRole");
    expect(html).toContain('maxLength="255"');
    expect(html).toContain('maxLength="100000"');
    expect(html).toMatch(/<button[^>]*type="submit"[^>]*disabled/);
    expect(html).not.toContain(t.errors.titleRequired);
  });

  test("an edit shows the loaded policy in the form, with its owner who has left by name", () => {
    const html = render(true, makePolicyDetail({ title: "Backup policy" }));
    expect(html).toContain(t.editTitle.replace("{key}", "KPOL-03"));
    expect(html).toContain('value="Backup policy"');
    expect(html).toContain("Ada Lovelace");
    expect(html).toContain("# Access");
    expect(html).toContain("KCTL-01 · MFA on admin accounts");
  });

  test("members that cannot be loaded show the picker's error with a retry", () => {
    membersFail = true;
    try {
      expect(render(false, null)).toContain(en.compliance.register.pickerError);
    } finally {
      membersFail = false;
    }
  });

  test("an edit whose detail cannot be read shows the error instead of the form", () => {
    const html = render(true, null);
    expect(html).toContain(en.compliance.register.detailLoadError);
    expect(html).not.toContain(t.fields.body);
  });
});
