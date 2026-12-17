import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import type { Runbook } from "../schemas";

// The runbook read, the viewer and the router are replaced, so the page
// renders the runbook it is given to a reader who may not edit it.
const actualHooks = { ...(await import("../hooks/use-runbooks")) };
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

let runbook: Runbook;
mock.module("../hooks/use-runbooks", () => ({
  ...actualHooks,
  useRunbook: () => ({
    data: { success: true, message: "ok", data: runbook },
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
  mock.module("../hooks/use-runbooks", () => actualHooks);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { RunbookDetail } = await import("./runbook-detail");

function makeRunbook(over: Partial<Runbook> = {}): Runbook {
  return {
    id: "rb-1",
    key: "KRBK-01",
    number: 1,
    title: "Restore the database",
    description: null,
    steps: [
      {
        id: "st-1",
        title: "Restore",
        instructions: "Restore to scratch.",
        command: null,
        expectedOutcome: "The server answers.",
      },
    ],
    controls: [{ id: "ct-1", key: "KCTL-05", name: "Tested restores", outcome: "PASS" }],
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

function render(shown: Runbook): string {
  runbook = shown;
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="UTC">
      <RunbookDetail runbookId={shown.id} />
    </NextIntlClientProvider>
  );
}

describe("RunbookDetail links", () => {
  test("lists each linked control and asset with a link to its page", () => {
    const html = render(makeRunbook());
    expect(html).toContain(en.runbooks.fields.controls);
    expect(html).toContain('href="/compliance/controls/KCTL-05"');
    expect(html).toContain("Tested restores");
    expect(html).toContain(en.runbooks.fields.assets);
    expect(html).toContain('href="/compliance/assets/KAST-03"');
    expect(html).toContain("Production database");
  });

  test("says so when nothing is linked", () => {
    const html = render(makeRunbook({ controls: [], assets: [] }));
    expect(html).toContain(en.runbooks.detail.noControls);
    expect(html).toContain(en.runbooks.detail.noAssets);
    expect(html).not.toContain("KCTL-05");
  });
});
