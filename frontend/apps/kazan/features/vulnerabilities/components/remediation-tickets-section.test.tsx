import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";

// The ticket list and the link are stand-ins; the section and its messages
// are real. Each test sets the state the ticket list query is in.
let ticketParams: Record<string, unknown> | undefined;
let queryState: {
  isPending: boolean;
  isError: boolean;
  data?: { data: { id: string; key: string; title: string; status: string }[] };
};

const actualAllTickets = { ...(await import("@/features/all-tickets/hooks/use-all-tickets")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

mock.module("@/features/all-tickets/hooks/use-all-tickets", () => ({
  ...actualAllTickets,
  useAllTickets: (params: Record<string, unknown>) => {
    ticketParams = params;
    return { ...queryState, isFetching: false, refetch: () => undefined };
  },
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ href, children }: { href: string; children?: ReactNode }) => (
    <a href={href}>{children}</a>
  ),
}));

afterAll(() => {
  mock.module("@/features/all-tickets/hooks/use-all-tickets", () => actualAllTickets);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { RemediationTicketsSection } = await import("./remediation-tickets-section");

const t = en.vulnerabilities.remediation;

function markup(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="UTC">
      <RemediationTicketsSection vulnerabilityId="vulnerability-1" />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  ticketParams = undefined;
  queryState = { isPending: false, isError: false, data: { data: [] } };
});

describe("RemediationTicketsSection", () => {
  test("lists the tickets filtered by the vulnerability, each linked to its page", () => {
    queryState.data = {
      data: [
        { id: "t-1", key: "SEC-1", title: "Upgrade OpenSSL", status: "IN_PROGRESS" },
        { id: "t-2", key: "SEC-2", title: "Rebuild the API image", status: "TODO" },
      ],
    };
    const html = markup();

    expect(ticketParams).toEqual({ vulnerabilityId: "vulnerability-1" });
    expect(html).toContain(t.title);
    expect(html).toContain('href="/ticket/SEC-1"');
    expect(html).toContain("Upgrade OpenSSL");
    expect(html).toContain('href="/ticket/SEC-2"');
    expect(html).not.toContain(t.empty);
  });

  test("says so when no ticket fixes the vulnerability", () => {
    expect(markup()).toContain(t.empty);
  });

  test("shows a loading placeholder while the tickets load", () => {
    queryState = { isPending: true, isError: false };
    const html = markup();

    expect(html).toContain('aria-busy="true"');
    expect(html).not.toContain(t.empty);
  });

  test("shows a load error with a retry instead of an empty list", () => {
    queryState = { isPending: false, isError: true };
    const html = markup();

    expect(html).toContain('role="alert"');
    expect(html).toContain(en.compliance.register.loadError);
    expect(html).not.toContain(t.empty);
  });
});
