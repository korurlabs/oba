import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import type { Playbook } from "../schemas";

// The playbook read, the viewer and the router are replaced, so the page
// renders the playbook it is given to a reader who may not edit it.
const actualHooks = { ...(await import("../hooks/use-playbooks")) };
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

let playbook: Playbook;
mock.module("../hooks/use-playbooks", () => ({
  ...actualHooks,
  usePlaybook: () => ({
    data: { success: true, message: "ok", data: playbook },
    isPending: false,
    isError: false,
    isFetching: false,
    error: null,
    refetch: () => undefined,
  }),
}));
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({ data: undefined }),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ push: () => undefined, replace: () => undefined }),
  Link: ({ children, href }: { children: ReactNode; href: string }) => (
    <a href={String(href)}>{children}</a>
  ),
}));
afterAll(() => {
  mock.module("../hooks/use-playbooks", () => actualHooks);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { PlaybookDetail } = await import("./playbook-detail");

function makePlaybook(over: Partial<Playbook> = {}): Playbook {
  return {
    id: "pb-1",
    key: "KPBK-02",
    number: 2,
    title: "Ransomware response",
    description: null,
    runbooks: [{ runbookId: "rb-1", runbookKey: "KRBK-01", runbookTitle: "Restore" }],
    controls: [{ id: "ct-1", key: "KCTL-05", name: "Incident response", outcome: "PASS" }],
    assets: [{ id: "as-1", key: "KAST-03", name: "Production database", criticality: "HIGH" }],
    updatedById: null,
    updatedByFirstName: null,
    updatedByLastName: null,
    createdAt: "2026-12-08T10:00:00Z",
    updatedAt: "2026-12-08T11:00:00Z",
    version: 1,
    ...over,
  };
}

function render(shown: Playbook): string {
  playbook = shown;
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="UTC">
      <PlaybookDetail playbookId={shown.id} />
    </NextIntlClientProvider>
  );
}

describe("PlaybookDetail links", () => {
  test("lists each linked control and runbook asset with a link to its page", () => {
    const html = render(makePlaybook());
    expect(html).toContain(en.playbooks.fields.controls);
    expect(html).toContain('href="/compliance/controls/KCTL-05"');
    expect(html).toContain("Incident response");
    expect(html).toContain(en.playbooks.fields.assets);
    expect(html).toContain(en.playbooks.detail.assetsFromRunbooks);
    expect(html).toContain('href="/compliance/assets/KAST-03"');
    expect(html).toContain("Production database");
  });

  test("says so when nothing is linked", () => {
    const html = render(makePlaybook({ controls: [], assets: [] }));
    expect(html).toContain(en.playbooks.detail.noControls);
    expect(html).toContain(en.playbooks.detail.noAssets);
    expect(html).not.toContain("KCTL-05");
    expect(html).not.toContain(en.playbooks.detail.assetsFromRunbooks);
  });
});
