import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { FormProvider, useForm, type Control } from "react-hook-form";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import type { TicketDetailResponse, TicketFormValues } from "../schemas";

// The user, the links and the ticket link are stand-ins; the lists come from
// a query cache filled up front, so no request goes out.
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualKeyLink = { ...(await import("./ticket-key-link")) };

const meRole = "MEMBER";
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({
    data: {
      data: {
        id: "user-1",
        defaultOrganizationId: "org-1",
        organizations: [{ id: "org-1", name: "Org", role: meRole }],
      },
    },
  }),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ href, children }: { href: string; children?: ReactNode }) => (
    <a href={href}>{children}</a>
  ),
}));
mock.module("./ticket-key-link", () => ({
  ...actualKeyLink,
  TicketKeyLink: ({ ticketKey, children }: { ticketKey: string; children?: ReactNode }) => (
    <a href={`/ticket/${ticketKey}`}>{children}</a>
  ),
}));

afterAll(() => {
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("./ticket-key-link", () => actualKeyLink);
});

const { TicketDrillSection } = await import("./ticket-drill-section");
const { PLAYBOOK_KEYS } = await import("@/features/playbooks/hooks/query-keys");
const { CONTROL_KEYS, RISK_KEYS } = await import("@/features/compliance/hooks/query-keys");

const t = en.ticket.drill;
const messages = { ...shared, ...en };

const savedDrill: TicketDetailResponse["drill"] = {
  type: "BACKUP_RESTORE",
  playbookId: "pb-1",
  playbookKey: "KPBK-03",
  playbookTitle: "Restore the database",
  intervalMonths: 6,
  previousTicketId: "t-41",
  previousTicketKey: "OPS-41",
  nextTicketId: null,
  nextTicketKey: null,
};

function Harness({ ticket }: { ticket: TicketDetailResponse | null }) {
  const form = useForm<TicketFormValues>({ defaultValues: { type: "DRILL" } });
  return (
    <FormProvider {...form}>
      <TicketDrillSection
        control={form.control as unknown as Control<TicketFormValues>}
        ticket={ticket}
        disabled={false}
      />
    </FormProvider>
  );
}

function markup(ticket: TicketDetailResponse | null): string {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, staleTime: Infinity } },
  });
  queryClient.setQueryData(PLAYBOOK_KEYS.list({ sortBy: "key", sortDirection: "asc" }), {
    data: [],
  });
  queryClient.setQueryData(RISK_KEYS.list({ sortBy: "key", sortDirection: "asc" }), { data: [] });
  queryClient.setQueryData(CONTROL_KEYS.list(), { data: [] });
  return renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
        <Harness ticket={ticket} />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
}

function drillTicket(drill: TicketDetailResponse["drill"]): TicketDetailResponse {
  return {
    drill,
    risks: [{ id: "r-1", key: "KRSK-07", title: "Backups cannot be restored" }],
    controls: [{ id: "c-1", key: "KCTL-52", title: "Restore tests" }],
  } as TicketDetailResponse;
}

describe("TicketDrillSection", () => {
  test("shows the drill fields under a Drill heading", () => {
    const html = markup(null);
    for (const label of [t.section, t.type, t.playbook, t.interval, t.risks, t.controls]) {
      expect(html).toContain(label);
    }
  });

  test("links nothing on a new ticket", () => {
    const html = markup(null);
    expect(html).not.toContain("href=");
  });

  test("links the saved playbook, the previous drill, the risks and the controls", () => {
    const html = markup(drillTicket(savedDrill));
    expect(html).toContain('href="/playbooks/pb-1"');
    expect(html).toContain("KPBK-03 · Restore the database");
    expect(html).toContain(t.previousTicket);
    expect(html).toContain('href="/ticket/OPS-41"');
    expect(html).not.toContain(t.nextTicket);
    expect(html).toContain('href="/compliance/risks?selected=r-1"');
    expect(html).toContain('href="/compliance/controls?key=KCTL-52"');
  });

  test("links the next drill once this one opened it", () => {
    const html = markup(
      drillTicket({ ...savedDrill, nextTicketId: "t-87", nextTicketKey: "OPS-87" })
    );
    expect(html).toContain(t.nextTicket);
    expect(html).toContain('href="/ticket/OPS-87"');
  });

  test("names a deleted playbook instead of linking it", () => {
    const html = markup(drillTicket({ ...savedDrill, playbookKey: null, playbookTitle: null }));
    expect(html).toContain(t.deletedPlaybook);
    expect(html).not.toContain('href="/playbooks/pb-1"');
  });
});
