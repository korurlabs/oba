import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";

let me: unknown;

const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({ data: me ? { data: me } : undefined }),
}));
afterAll(() => {
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
});

const { BackupAccessGate } = await import("./backup-access-gate");

function markup(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <BackupAccessGate>
        <div data-marker="page" />
      </BackupAccessGate>
    </NextIntlClientProvider>
  );
}

const meWithRole = (role: string) => ({
  defaultOrganizationId: "org-1",
  organizations: [{ id: "org-1", name: "Acme", role }],
});

beforeEach(() => {
  me = undefined;
});

describe("BackupAccessGate", () => {
  test("shows the no-access state, naming the organization, and not the page for a guest", () => {
    me = meWithRole("GUEST");
    const html = markup();
    expect(html).not.toContain('data-marker="page"');
    expect(html).toContain(en.backupRuns.noAccess.title);
    expect(html).toContain("Acme");
  });

  test("renders the page for a member and while the user is unknown", () => {
    me = meWithRole("MEMBER");
    expect(markup()).toContain('data-marker="page"');
    me = undefined;
    expect(markup()).toContain('data-marker="page"');
  });
});
