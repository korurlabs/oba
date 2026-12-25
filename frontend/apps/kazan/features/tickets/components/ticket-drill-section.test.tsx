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

const { TicketDrillBrief, TicketDrillSection } = await import("./ticket-drill-section");
const { RUNBOOK_KEYS } = await import("@/features/runbooks/hooks/query-keys");
const { PLAYBOOK_KEYS } = await import("@/features/playbooks/hooks/query-keys");
const { TICKET_DRILL_CHAOS_FORM_FIELDS } = await import("../schemas");
const { ticketDrillFormValues } = await import("../lib/ticket-drill-form");

const t = en.ticket.drill;
const messages = { ...shared, ...en };

const savedDrill: NonNullable<TicketDetailResponse["drill"]> = {
  type: "PROCEDURE_TEST",
  runbookId: "rb-1",
  runbookKey: "KRBK-03",
  runbookTitle: "Restore the database",
  intervalMonths: 6,
  previousTicketId: "t-41",
  previousTicketKey: "OPS-41",
  nextTicketId: null,
  nextTicketKey: null,
};

const savedChaosDrill: NonNullable<TicketDetailResponse["drill"]> = {
  type: "CHAOS_EXPERIMENT",
  runbookId: null,
  runbookKey: null,
  runbookTitle: null,
  intervalMonths: 3,
  hypothesis: "Checkout answers within 2 seconds",
  scope: "Staging cluster only",
  allowedFaults: "Stop one node",
  abortConditions: "Error rate above 5%",
  rollback: "Restart the node",
  previousTicketId: null,
  previousTicketKey: null,
  nextTicketId: null,
  nextTicketKey: null,
};

const savedResponseDrill: NonNullable<TicketDetailResponse["drill"]> = {
  type: "RESPONSE_EXERCISE",
  runbookId: null,
  runbookKey: null,
  runbookTitle: null,
  playbookId: "pb-1",
  playbookKey: "KPBK-02",
  playbookTitle: "Ransomware response",
  intervalMonths: 12,
  previousTicketId: null,
  previousTicketKey: null,
  nextTicketId: null,
  nextTicketKey: null,
};

const CHAOS_LABELS = [t.hypothesis, t.scope, t.allowedFaults, t.abortConditions, t.rollback];

function Harness({
  ticket,
  disabled,
  values,
}: {
  ticket: TicketDetailResponse | null;
  disabled: boolean;
  values: Partial<TicketFormValues>;
}) {
  const form = useForm<TicketFormValues>({ defaultValues: { type: "DRILL", ...values } });
  return (
    <FormProvider {...form}>
      <TicketDrillSection
        control={form.control as unknown as Control<TicketFormValues>}
        ticket={ticket}
        disabled={disabled}
      />
      <div data-brief="">
        <TicketDrillBrief
          control={form.control as unknown as Control<TicketFormValues>}
          disabled={disabled}
        />
      </div>
    </FormProvider>
  );
}

function markup(
  ticket: TicketDetailResponse | null,
  options: { disabled?: boolean; values?: Partial<TicketFormValues> } = {}
): string {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, staleTime: Infinity } },
  });
  queryClient.setQueryData(RUNBOOK_KEYS.list({ sortBy: "key", sortDirection: "asc" }), {
    data: [],
  });
  queryClient.setQueryData(PLAYBOOK_KEYS.list({ sortBy: "key", sortDirection: "asc" }), {
    data: [],
  });
  const values = options.values ?? (ticket ? ticketDrillFormValues(ticket) : {});
  return renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
        <Harness ticket={ticket} disabled={options.disabled ?? false} values={values} />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
}

function drillTicket(drill: TicketDetailResponse["drill"]): TicketDetailResponse {
  return { drill } as TicketDetailResponse;
}

/** The `disabled` attribute, not the `disabled:` utility classes every textarea carries. */
const DISABLED_ATTRIBUTE = /\sdisabled=""/;

/** The text areas of the section, without those of the brief below it. */
function textareaTags(html: string): string[] {
  return html.split('<div data-brief="">')[0]!.match(/<textarea[^>]*>/g) ?? [];
}

/** The scenario and success criteria, rendered apart from the section. */
function briefOf(html: string): string {
  return html.split('<div data-brief="">')[1]!;
}

describe("TicketDrillSection", () => {
  test("shows the type and the interval under a Drill heading, and no risk or control picker", () => {
    const html = markup(null);
    for (const label of [t.section, t.type, t.interval]) {
      expect(html).toContain(label);
    }
    expect(html).not.toContain("Risks");
    expect(html).not.toContain("Controls");
    expect(html).not.toContain('name="drillRiskIds"');
    expect(html).not.toContain('name="drillControlIds"');
  });

  test("asks for neither a runbook, a playbook nor the experiment before a type is chosen", () => {
    const html = markup(null);
    expect(html).not.toContain(t.runbookPlaceholder);
    expect(html).not.toContain(t.playbookPlaceholder);
    expect(html).not.toContain(t.responseUnderTest);
    expect(textareaTags(html)).toEqual([]);
  });

  test("a procedure test shows the runbook picker, and no experiment fields", () => {
    const html = markup(null, { values: { drillType: "PROCEDURE_TEST" } });
    expect(html).toContain(t.runbook);
    expect(html).toContain(t.runbookPlaceholder);
    expect(html).not.toContain(t.playbookPlaceholder);
    expect(html).not.toContain(t.responseUnderTest);
    expect(textareaTags(html)).toEqual([]);
    for (const label of CHAOS_LABELS) {
      expect(html).not.toContain(label);
    }
  });

  test("a chaos experiment shows the five experiment fields, required, and no runbook picker", () => {
    const html = markup(null, { values: { drillType: "CHAOS_EXPERIMENT" } });
    expect(html).not.toContain(t.runbookPlaceholder);
    for (const label of CHAOS_LABELS) {
      expect(html).toContain(label);
    }
    const tags = textareaTags(html);
    expect(tags.map((tag) => tag.match(/name="([^"]+)"/)?.[1])).toEqual([
      ...TICKET_DRILL_CHAOS_FORM_FIELDS,
    ]);
    expect(tags.map((tag) => tag.match(/maxLength="(\d+)"/i)?.[1])).toEqual([
      "2000",
      "5000",
      "2000",
      "2000",
      "5000",
    ]);
  });

  test("a response exercise shows the required playbook picker, and no runbook or experiment fields", () => {
    const html = markup(null, { values: { drillType: "RESPONSE_EXERCISE" } });
    expect(html).toContain(t.playbook);
    expect(html).toContain(t.playbookPlaceholder);
    expect(html).not.toContain(t.responseUnderTest);
    expect(html).not.toContain(t.runbookPlaceholder);
    expect(textareaTags(html)).toEqual([]);
  });

  test("a chaos experiment offers the optional response under test above the five fields", () => {
    const html = markup(null, { values: { drillType: "CHAOS_EXPERIMENT" } });
    const picker = html.indexOf(t.responseUnderTest);
    expect(picker).toBeGreaterThan(-1);
    expect(picker).toBeLessThan(html.indexOf("<textarea"));
    expect(html).not.toContain(t.playbookPlaceholder);
  });

  test("a new drill has no outcome yet; a saved one shows the picker, empty until it is judged", () => {
    expect(markup(null)).not.toContain(t.outcomePlaceholder);
    const html = markup(drillTicket(savedResponseDrill));
    expect(html).toContain(t.outcome);
    expect(html).toContain(t.outcomePlaceholder);
  });

  test("a judged drill shows its outcome, scenario and success criteria", () => {
    const html = markup(
      drillTicket({
        ...savedResponseDrill,
        scenario: "Server deleted",
        successCriteria: "All rows are back",
        outcome: "PARTIALLY_PASSED",
      })
    );
    expect(html).toContain(t.outcomes.PARTIALLY_PASSED);
    expect(html).not.toContain(t.outcomePlaceholder);
    const brief = briefOf(html);
    expect(brief).toContain(t.scenario);
    expect(brief).toContain(">Server deleted</textarea>");
    expect(brief).toContain(t.successCriteria);
    expect(brief).toContain(">All rows are back</textarea>");
  });

  test("links the saved playbook of a response exercise", () => {
    const html = markup(drillTicket(savedResponseDrill));
    expect(html).toContain('href="/playbooks/pb-1"');
    expect(html).toContain("KPBK-02 · Ransomware response");
    expect(html).not.toContain("/runbooks/");
  });

  test("links the response a saved chaos experiment puts under test", () => {
    const html = markup(
      drillTicket({
        ...savedChaosDrill,
        playbookId: "pb-1",
        playbookKey: "KPBK-02",
        playbookTitle: "Ransomware response",
      })
    );
    expect(html).toContain('href="/playbooks/pb-1"');
  });

  test("names a deleted playbook instead of linking it", () => {
    const html = markup(
      drillTicket({ ...savedResponseDrill, playbookKey: null, playbookTitle: null })
    );
    expect(html).toContain(t.deletedPlaybook);
    expect(html).not.toContain('href="/playbooks/pb-1"');
  });

  test("shows a saved chaos experiment's fields, enabled while editable", () => {
    const html = markup(drillTicket(savedChaosDrill));
    expect(html).toContain("Checkout answers within 2 seconds");
    expect(html).toContain("Restart the node");
    for (const tag of textareaTags(html)) {
      expect(tag).not.toMatch(DISABLED_ATTRIBUTE);
    }
  });

  test("shows a saved chaos experiment's fields disabled when the ticket is read-only", () => {
    const html = markup(drillTicket(savedChaosDrill), { disabled: true });
    const tags = textareaTags(html);
    expect(tags).toHaveLength(5);
    for (const tag of tags) {
      expect(tag).toMatch(DISABLED_ATTRIBUTE);
    }
  });

  test("links no runbook for a saved chaos experiment", () => {
    const html = markup(drillTicket(savedChaosDrill));
    expect(html).not.toContain("/runbooks/");
    expect(html).not.toContain(t.deletedRunbook);
  });

  test("links nothing on a new ticket", () => {
    const html = markup(null);
    expect(html).not.toContain("href=");
  });

  test("links the saved runbook and the previous drill", () => {
    const html = markup(drillTicket(savedDrill));
    expect(html).toContain('href="/runbooks/rb-1"');
    expect(html).toContain("KRBK-03 · Restore the database");
    expect(html).toContain(t.previousTicket);
    expect(html).toContain('href="/ticket/OPS-41"');
    expect(html).not.toContain(t.nextTicket);
  });

  test("links the next drill once this one opened it", () => {
    const html = markup(
      drillTicket({ ...savedDrill, nextTicketId: "t-87", nextTicketKey: "OPS-87" })
    );
    expect(html).toContain(t.nextTicket);
    expect(html).toContain('href="/ticket/OPS-87"');
  });

  test("names a deleted runbook instead of linking it", () => {
    const html = markup(drillTicket({ ...savedDrill, runbookKey: null, runbookTitle: null }));
    expect(html).toContain(t.deletedRunbook);
    expect(html).not.toContain('href="/runbooks/rb-1"');
  });
});
