import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import type { AssetListResponse } from "../schemas";
import { makeAsset } from "../testing/make-asset";

// The dialog's content sits in a portal that a static render leaves out, so the
// dialog shows it in place; the save hooks, the detail read and the member
// query are replaced. The form body is real.
const actualDialog = { ...(await import("@/components/ui/dialog")) };
const actualAssets = { ...(await import("../hooks/use-assets")) };
const actualMembers = { ...(await import("@/features/users/hooks/use-organization-members")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
const idleMutation = () => ({ isPending: false, mutate: () => undefined });
const emptyQuery = () => ({
  data: undefined,
  isPending: false,
  isError: false,
  isFetching: false,
  refetch: () => undefined,
});

mock.module("@/components/ui/dialog", () => ({
  ...actualDialog,
  Dialog: passthrough,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
}));
// The suppliers the supplier picker offers, or a failed load.
let suppliers: { id: string; name: string }[] = [{ id: "rel-1", name: "Microsoft" }];
let suppliersFail = false;
mock.module("../hooks/use-assets", () => ({
  ...actualAssets,
  useCreateAsset: idleMutation,
  useUpdateAsset: idleMutation,
  useAssetDetail: emptyQuery,
  useAssetSupplierCandidates: () => ({
    ...emptyQuery(),
    isError: suppliersFail,
    data: suppliersFail ? undefined : { success: true, message: "ok", data: suppliers },
  }),
}));
// The members the owner picker offers: one active person, unless the list fails.
let membersFail = false;
const member = {
  id: "m-1",
  userId: "0b6d2f4e-1c3a-4e5b-8f9a-1d2c3b4a5e6f",
  email: "ada@example.com",
  firstName: "Ada",
  lastName: "Lovelace",
  role: "MEMBER",
  status: "ACTIVE",
  positions: ["CTO"],
};
mock.module("@/features/users/hooks/use-organization-members", () => ({
  ...actualMembers,
  useOrganizationMembers: () => ({
    ...emptyQuery(),
    isError: membersFail,
    data: membersFail ? undefined : { success: true, message: "ok", data: [member] },
  }),
}));
afterAll(() => {
  mock.module("@/components/ui/dialog", () => actualDialog);
  mock.module("../hooks/use-assets", () => actualAssets);
  mock.module("@/features/users/hooks/use-organization-members", () => actualMembers);
});

const { AssetDialog } = await import("./asset-dialog");

const fields = en.compliance.assets.fields;
// The shared select reads its empty-list text from the shared messages.
const messages = { ...shared, ...en };

function render(asset?: AssetListResponse): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      <AssetDialog asset={asset} open onOpenChange={() => undefined} />
    </NextIntlClientProvider>
  );
}

describe("AssetDialog owner", () => {
  test("a new asset picks its owner from the members, with no owner role field", () => {
    const html = render();
    expect(html).toContain(fields.owner);
    expect(html).toContain(fields.ownerHint);
    expect(html).toContain(fields.ownerPlaceholder);
    expect(html).not.toContain("ownerRole");
  });

  test("an edit shows the saved owner by name", () => {
    expect(render(makeAsset())).toContain("Ada Lovelace");
  });

  test("an owner who left the organization stays shown by name", () => {
    const asset = makeAsset({ owner: { id: "u-gone", firstName: "Grace", lastName: "Hopper" } });
    expect(render(asset)).toContain("Grace Hopper");
  });

  test("members that cannot be loaded show the picker's error with a retry", () => {
    membersFail = true;
    try {
      expect(render()).toContain(en.compliance.register.pickerError);
    } finally {
      membersFail = false;
    }
  });
});

describe("AssetDialog supplier", () => {
  test("a new asset starts with no supplier and no hint outside third-party services", () => {
    const html = render();
    expect(html).toContain(fields.supplier);
    expect(html).toContain(fields.noSupplier);
    expect(html).not.toContain(fields.supplierHint);
  });

  test("a third-party service without a supplier gets the hint", () => {
    const service = makeAsset({ category: "THIRD_PARTY_SERVICE" });
    expect(render(service)).toContain(fields.supplierHint);
    const supplied = makeAsset({
      category: "THIRD_PARTY_SERVICE",
      supplier: { id: "rel-1", name: "Microsoft" },
    });
    const html = render(supplied);
    expect(html).not.toContain(fields.supplierHint);
    expect(html).toContain("Microsoft");
  });

  test("a saved supplier that Otak no longer lists as one stays shown by name", () => {
    const asset = makeAsset({ supplier: { id: "rel-gone", name: "Old Vendor" } });
    expect(render(asset)).toContain("Old Vendor");
  });

  test("no suppliers in Otak shows the empty state with a link to Otak's relations", () => {
    suppliers = [];
    try {
      const html = render();
      expect(html).toContain(fields.noSuppliers);
      expect(html).toMatch(/href="[^"]*\/relations"/);
    } finally {
      suppliers = [{ id: "rel-1", name: "Microsoft" }];
    }
  });

  test("suppliers that cannot be loaded show the picker's error with a retry", () => {
    suppliersFail = true;
    try {
      expect(render()).toContain(en.compliance.register.pickerError);
    } finally {
      suppliersFail = false;
    }
  });
});
