import { afterAll, afterEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import shared from "@oba/shared/locales/en.json";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import type { RelationQueryRequest } from "@/features/relations/schemas";
import en from "@/locales/en.json";

// The dialog renders in place of its portal. The select offers its options as
// buttons and, like the real one, none of them while it loads. The customers
// stay unanswered until the test releases them; React Query is real.
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualForm = { ...(await import("@oba/shared/features/form")) };
const actualApi = { ...(await import("@/features/relations/api")) };
const actualOrganization = {
  ...(await import("@oba/shared/features/organizations/hooks/use-organization-id")),
};
const actualReachOut = { ...(await import("./reach-out-dialog")) };
let answerCustomers: () => void = () => undefined;

const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: ({ open, children }: { open: boolean; children?: ReactNode }) =>
    open ? <div>{children}</div> : null,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: passthrough,
  DialogDescription: passthrough,
}));
mock.module("@oba/shared/features/form", () => ({
  ...actualForm,
  SelectFieldStandalone: ({
    options,
    isLoading,
    onValueChange,
  }: {
    options: { value: string; label: string }[];
    isLoading?: boolean;
    onValueChange: (value: string) => void;
  }) => (
    <div>
      {isLoading
        ? "Loading options"
        : options.map((option) => (
            <button key={option.value} type="button" onClick={() => onValueChange(option.value)}>
              {option.label}
            </button>
          ))}
    </div>
  ),
}));
mock.module("@/features/relations/api", () => ({
  ...actualApi,
  listRelations: (params: RelationQueryRequest) => {
    const isCustomer = params.type?.includes("CUSTOMER");
    const name = isCustomer ? "Customer BV" : "Lead BV";
    const answer = { success: true, message: "ok", data: [{ id: name, name }] };
    if (!isCustomer) return Promise.resolve(answer);
    return new Promise((resolve) => {
      answerCustomers = () => resolve(answer);
    });
  },
}));
mock.module("@oba/shared/features/organizations/hooks/use-organization-id", () => ({
  useOrganizationId: () => "organization-1",
}));
mock.module("./reach-out-dialog", () => ({ ...actualReachOut, ReachOutDialog: () => null }));

const { ReachOutButton } = await import("./reach-out-button");

afterEach(cleanup);
afterAll(() => {
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("@oba/shared/features/form", () => actualForm);
  mock.module("@/features/relations/api", () => actualApi);
  mock.module(
    "@oba/shared/features/organizations/hooks/use-organization-id",
    () => actualOrganization
  );
  mock.module("./reach-out-dialog", () => actualReachOut);
});

describe("ReachOutButton", () => {
  test("offers no relation of the previous type while those of the new type load", async () => {
    const screen = await renderLive(
      <QueryClientProvider client={new QueryClient()}>
        <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="UTC">
          <ReachOutButton />
        </NextIntlClientProvider>
      </QueryClientProvider>
    );
    await screen.byText(en.outreaches.reachOut.button)!.click();
    await screen.settle();
    expect(screen.byText("Lead BV")).not.toBeNull();

    await screen.byText(en.relations.types.CUSTOMER)!.click();
    await screen.settle();
    expect(screen.byText("Lead BV")).toBeNull();
    expect(screen.text()).toContain("Loading options");

    await screen.act(() => answerCustomers());
    await screen.settle();
    expect(screen.byText("Customer BV")).not.toBeNull();
    expect(screen.byText("Lead BV")).toBeNull();
  });
});
