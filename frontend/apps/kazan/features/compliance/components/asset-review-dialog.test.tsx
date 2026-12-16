import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import type { AssetDiscoveryStatus, AssetListResponse } from "../schemas";
import { makeAsset } from "../testing/make-asset";

// The dialog's content sits in a portal that a static render leaves out, so the
// dialog shows it in place; the review mutation, the parent picker and the
// member query are replaced. The form body is real.
const actualDialog = { ...(await import("@/components/ui/dialog")) };
const actualDiscovery = { ...(await import("../hooks/use-discovery")) };
const actualAssetPicker = { ...(await import("../hooks/use-asset-picker")) };
const actualMembers = { ...(await import("@/features/users/hooks/use-organization-members")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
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
mock.module("../hooks/use-discovery", () => ({
  ...actualDiscovery,
  useReviewAssets: () => ({ isPending: false, mutate: () => undefined }),
}));
mock.module("../hooks/use-asset-picker", () => ({
  ...actualAssetPicker,
  useAssetPicker: () => ({
    options: [],
    onSearchChange: () => undefined,
    isLoading: false,
    query: emptyQuery(),
  }),
}));
let membersFail = false;
mock.module("@/features/users/hooks/use-organization-members", () => ({
  ...actualMembers,
  useOrganizationMembers: () => ({
    ...emptyQuery(),
    isError: membersFail,
    data: membersFail ? undefined : { success: true, message: "ok", data: [] },
  }),
}));
afterAll(() => {
  mock.module("@/components/ui/dialog", () => actualDialog);
  mock.module("../hooks/use-discovery", () => actualDiscovery);
  mock.module("../hooks/use-asset-picker", () => actualAssetPicker);
  mock.module("@/features/users/hooks/use-organization-members", () => actualMembers);
});

const { AssetReviewDialog } = await import("./asset-review-dialog");

const assets = en.compliance.assets;
const messages = { ...shared, ...en };
// The keep hint as the static render escapes its apostrophe.
const keepHint = assets.review.keepHint.replaceAll("'", "&#x27;");
const find = (overrides: Partial<AssetListResponse> = {}) =>
  makeAsset({ source: "AZURE", discoveryStatus: "NEW", key: null, ...overrides });

function render(status: AssetDiscoveryStatus, selected: AssetListResponse[]): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      <AssetReviewDialog
        assets={selected}
        status={status}
        open
        onOpenChange={() => undefined}
        onReviewed={() => undefined}
      />
    </NextIntlClientProvider>
  );
}

describe("AssetReviewDialog owner", () => {
  test("taking a find without an owner into scope asks for the owner from the members", () => {
    const html = render("IN_SCOPE", [find({ owner: null, ownerPositions: [] })]);
    expect(html).toContain(assets.fields.owner);
    expect(html).toContain(assets.fields.ownerHint);
    expect(html).not.toContain(keepHint);
  });

  test("finds that all have an owner and levels may keep their own", () => {
    const html = render("IN_SCOPE", [find()]);
    expect(html).toContain(assets.fields.owner);
    expect(html).toContain(keepHint);
  });

  test("only in scope asks for an owner", () => {
    expect(render("IGNORED", [find()])).not.toContain(assets.fields.ownerHint);
    expect(render("NEW", [find()])).not.toContain(assets.fields.owner);
  });

  test("members that cannot be loaded show the picker's error with a retry", () => {
    membersFail = true;
    try {
      expect(render("IN_SCOPE", [find()])).toContain(en.compliance.register.pickerError);
    } finally {
      membersFail = false;
    }
  });
});
