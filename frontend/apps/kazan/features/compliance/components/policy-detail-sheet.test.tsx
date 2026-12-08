import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import type { PolicyDetailResponse, PolicyListResponse } from "../schemas";
import { makePolicyDetail, makePolicyRow } from "../testing/make-policy";

// The panel sits in a portal that a static render leaves out, so it shows in
// place. A static render cannot click, so the stand-in button records each
// onClick by its label and the tests call it. The detail read is replaced;
// the panel and its messages are real.
const actualSheet = { ...(await import("@oba/ui/components/sheet")) };
const actualButton = { ...(await import("@/components/ui/button")) };
const actualPolicies = { ...(await import("../hooks/use-policies")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;

const clicks = new Map<string, { onClick?: () => void; disabled: boolean }>();
// A button's label is its text children; the icon beside it carries no text.
function textOf(node: ReactNode): string {
  if (typeof node === "string" || typeof node === "number") return String(node);
  if (Array.isArray(node)) return node.map(textOf).join("").trim();
  return "";
}

mock.module("@oba/ui/components/sheet", () => ({
  ...actualSheet,
  Sheet: passthrough,
  SheetContent: passthrough,
  SheetHeader: passthrough,
  SheetTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  SheetDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
}));
mock.module("@/components/ui/button", () => ({
  ...actualButton,
  Button: ({
    children,
    onClick,
    disabled,
  }: {
    children?: ReactNode;
    onClick?: () => void;
    disabled?: boolean;
  }) => {
    clicks.set(textOf(children), { onClick, disabled: !!disabled });
    return <button type="button">{children}</button>;
  },
}));

type DetailState = "loaded" | "loading" | "error";
let state: DetailState = "loaded";
let detail: PolicyDetailResponse = makePolicyDetail();
mock.module("../hooks/use-policies", () => ({
  ...actualPolicies,
  usePolicyDetail: () => ({
    data: state === "loaded" ? { success: true, message: "ok", data: detail } : undefined,
    isPending: state === "loading",
    isError: state === "error",
    isFetching: false,
    refetch: () => undefined,
  }),
}));
afterAll(() => {
  mock.module("@oba/ui/components/sheet", () => actualSheet);
  mock.module("@/components/ui/button", () => actualButton);
  mock.module("../hooks/use-policies", () => actualPolicies);
});

const { PolicyDetailSheet } = await import("./policy-detail-sheet");

const t = en.compliance.policies;
const edits: PolicyListResponse[] = [];
const deletes: PolicyListResponse[] = [];

function render(canManage: boolean, row: PolicyListResponse = makePolicyRow()): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <PolicyDetailSheet
        policy={row}
        open
        canManage={canManage}
        onOpenChange={() => undefined}
        onEdit={(policy) => edits.push(policy)}
        onDelete={(policy) => deletes.push(policy)}
      />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  clicks.clear();
  edits.length = 0;
  deletes.length = 0;
  state = "loaded";
  detail = makePolicyDetail();
});

describe("PolicyDetailSheet content", () => {
  test("shows the owner, controls and text as written", () => {
    const html = render(false);
    expect(html).toContain("KPOL-03");
    expect(html).toContain(t.ownedBy.replace("{role}", "CISO"));
    expect(html).toContain('href="/compliance/controls?key=KCTL-01"');
    expect(html).toContain("# Access\n\n- Use MFA");
    expect(html).toContain("whitespace-pre-wrap");
  });

  test("a policy without controls says so", () => {
    detail = makePolicyDetail({ controls: [], controlIds: [] });
    expect(render(false)).toContain(t.detail.noControls);
  });

  test("a failed read shows the error with a retry, a pending read the loading text", () => {
    state = "error";
    expect(render(false)).toContain(en.compliance.register.detailLoadError);
    state = "loading";
    const html = render(false);
    expect(html).toContain('aria-busy="true"');
    expect(html).not.toContain(en.compliance.register.detailLoadError);
  });
});

describe("PolicyDetailSheet actions", () => {
  test("an admin gets Edit and Delete", () => {
    render(true);
    expect([...clicks.keys()]).toEqual([t.edit, en.common.delete]);
  });

  test("a member sees no write action", () => {
    const html = render(false);
    expect(clicks.has(t.edit)).toBe(false);
    expect(clicks.has(en.common.delete)).toBe(false);
    expect(html).not.toContain(t.edit);
  });

  test("Edit hands the policy row to the editor", () => {
    const row = makePolicyRow();
    render(true, row);
    clicks.get(t.edit)?.onClick?.();
    expect(edits).toEqual([row]);
  });

  test("Delete only asks for the confirmation; it removes nothing itself", () => {
    const row = makePolicyRow();
    render(true, row);
    clicks.get(en.common.delete)?.onClick?.();
    expect(deletes).toEqual([row]);
  });
});
