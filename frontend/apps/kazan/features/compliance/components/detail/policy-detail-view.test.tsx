import { afterAll, afterEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import { NO_VALUE } from "../../lib/display";
import type { PolicyDetailResponse } from "../../schemas";
import { makePolicyDetail } from "../../testing/make-policy";

// The policy reads, the delete, the viewer, the router, the edit dialog, the
// text editor and the mentions panel are replaced, so the page renders the
// policy it is given. The real panel needs a session and a query client.
const actualPolicies = { ...(await import("../../hooks/use-policies")) };
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualDialog = { ...(await import("../policy-dialog")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualMentions = { ...(await import("@oba/shared/features/mentions")) };
const actualEditor = { ...(await import("@oba/shared/components/markdown-editor-lazy")) };
let policy: PolicyDetailResponse = makePolicyDetail();
let detailFailed = false;
const loaded = <T,>(data: T) => ({
  data: { success: true, message: "ok", data },
  isPending: false,
  isError: false,
  isFetching: false,
  refetch: () => undefined,
});
mock.module("../../hooks/use-policies", () => ({
  ...actualPolicies,
  usePolicyByKey: () => loaded([policy]),
  usePolicyDetail: () => (detailFailed ? { ...loaded(undefined), isError: true } : loaded(policy)),
  useDeletePolicy: () => ({ isPending: false, mutate: () => undefined }),
}));
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({ data: undefined }),
}));
mock.module("../policy-dialog", () => ({ ...actualDialog, PolicyDialog: () => null }));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ push: () => undefined, replace: () => undefined }),
}));
mock.module("@oba/shared/features/mentions", () => ({
  ...actualMentions,
  MentionedInPanel: ({ type, id }: { type: string; id: string }) => (
    <div data-mentioned-in={`${type}:${id}`} />
  ),
}));
mock.module("@oba/shared/components/markdown-editor-lazy", () => ({
  ...actualEditor,
  MarkdownEditor: ({ mentions }: { mentions?: boolean }) => (
    <div data-editor-mentions={String(mentions ?? false)} />
  ),
}));
afterAll(() => {
  mock.module("../../hooks/use-policies", () => actualPolicies);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
  mock.module("../policy-dialog", () => actualDialog);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/features/mentions", () => actualMentions);
  mock.module("@oba/shared/components/markdown-editor-lazy", () => actualEditor);
});

const { PolicyDetailView } = await import("./policy-detail-view");

const t = en.compliance.policies;

function render(shown: PolicyDetailResponse): string {
  policy = shown;
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="UTC">
      <PolicyDetailView policyKey="KPOL-03" />
    </NextIntlClientProvider>
  );
}

describe("PolicyDetailView owner", () => {
  test("names the owner in the subtitle and the properties, with their positions", () => {
    const html = render(makePolicyDetail({ ownerPositions: ["CISO", "DPO"] }));
    expect(html).toContain(t.ownedBy.replace("{owner}", "Ada Lovelace"));
    expect(html).toContain(t.columns.position);
    expect(html).toContain("CISO, DPO");
  });

  test("an owner without positions shows a dash for the position", () => {
    const dashes = (html: string) => html.split(NO_VALUE).length - 1;
    const withPosition = render(makePolicyDetail());
    const without = render(makePolicyDetail({ ownerPositions: [] }));
    expect(dashes(without)).toBe(dashes(withPosition) + 1);
  });

  test("an owner who is gone is shown by id", () => {
    const owner = { id: "u-gone", firstName: null, lastName: null };
    expect(render(makePolicyDetail({ owner }))).toContain(t.ownedBy.replace("{owner}", "u-gone"));
  });
});

describe("PolicyDetailView text", () => {
  /** Whether mentions are on, for each Markdown editor on the page. */
  function editorMentions(html: string): string[] {
    return [...html.matchAll(/data-editor-mentions="([^"]+)"/g)].map((match) => match[1]!);
  }

  test("the policy's text shows its mentions", () => {
    const html = render(makePolicyDetail({ body: "Rotate every key." }));
    expect(editorMentions(html)).toEqual(["true"]);
  });
});

describe("PolicyDetailView mentions", () => {
  const PANEL = 'data-mentioned-in="COMPLIANCE_POLICY:policy-1"';

  afterEach(() => {
    detailFailed = false;
  });

  test("shows what mentions the policy, by its id", () => {
    expect(render(makePolicyDetail())).toContain(PANEL);
  });

  test("still shows it when the policy's text cannot be read", () => {
    detailFailed = true;
    const html = render(makePolicyDetail());
    expect(html).toContain(en.compliance.register.loadError);
    expect(html).toContain(PANEL);
  });
});
