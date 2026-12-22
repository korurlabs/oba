import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import type { ApiResponse } from "@oba/shared/schema";
import en from "@/locales/en.json";
import { TICKET_KEYS } from "../hooks/query-keys";
import type { TicketExpirationRemindersResponse, TicketExpirationResponse } from "../schemas";

// The reminders come from the query cache as the GET put them there, and the
// ticket link is a stand-in; the hook, the component and the messages are real.
const actualKeyLink = { ...(await import("./ticket-key-link")) };
mock.module("./ticket-key-link", () => ({
  ...actualKeyLink,
  TicketKeyLink: ({ ticketKey, children }: { ticketKey: string; children?: ReactNode }) => (
    <a href={`/ticket/${ticketKey}`}>{children}</a>
  ),
}));
afterAll(() => {
  mock.module("./ticket-key-link", () => actualKeyLink);
});

const { TicketExpirationReminders } = await import("./ticket-expiration-reminders");

const BOARD_ID = "b1";
const TICKET_ID = "t1";
const t = en.ticket.expiration;

const expiration: TicketExpirationResponse = {
  type: "CERTIFICATE",
  expiresAt: "2099-03-31T21:59:59.999Z",
  firstReminderDays: 90,
  renewalMonths: 12,
  assetId: null,
  assetKey: null,
  assetName: null,
  previousTicketId: null,
  previousTicketKey: null,
  nextTicketId: null,
  nextTicketKey: null,
};

function render(
  reminders: TicketExpirationRemindersResponse,
  shown: TicketExpirationResponse = expiration,
): string {
  const queryClient = new QueryClient();
  queryClient.setQueryData<ApiResponse<TicketExpirationRemindersResponse>>(
    TICKET_KEYS.expirationReminders(BOARD_ID, TICKET_ID),
    { success: true, message: "", data: reminders },
  );
  return renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <TicketExpirationReminders boardId={BOARD_ID} ticketId={TICKET_ID} expiration={shown} />
      </NextIntlClientProvider>
    </QueryClientProvider>,
  );
}

describe("TicketExpirationReminders", () => {
  test("says nothing was sent and nothing is planned when both lists are empty", () => {
    const html = render({ sent: [], planned: [] });
    expect(html).toContain(t.reminders.sent);
    expect(html).toContain(t.reminders.noneSent);
    expect(html).toContain(t.reminders.planned);
    expect(html).toContain(t.reminders.nonePlanned);
  });

  test("lists a sent reminder with its person, step, expiry and send moment", () => {
    const html = render({
      sent: [
        {
          recipientId: "u1",
          recipientFirstName: "Ada",
          recipientLastName: "Lovelace",
          leadDays: 90,
          expiresAt: "2099-03-31T21:59:59.999Z",
          sentAt: "2098-12-31T07:00:12Z",
        },
        {
          recipientId: "u2",
          recipientFirstName: null,
          recipientLastName: null,
          leadDays: 0,
          expiresAt: "2098-03-31T21:59:59.999Z",
          sentAt: "2098-04-01T07:00:00Z",
        },
      ],
      planned: [],
    });
    expect(html).toContain("Ada Lovelace");
    expect(html).toContain("90 days before");
    expect(html).toContain("expiry Mar 31, 2099");
    expect(html).toContain("Dec 31, 2098, 07:00");
    expect(html).toContain(t.reminders.unknownPerson);
    expect(html).toContain(t.reminders.atExpiry);
    expect(html).toContain("expiry Mar 31, 2098");
    expect(html).not.toContain(t.reminders.noneSent);
    expect(html.indexOf("Ada Lovelace")).toBeLessThan(html.indexOf(t.reminders.unknownPerson));
  });

  test("lists each planned step with its due day and the people it goes to", () => {
    const html = render({
      sent: [],
      planned: [
        {
          leadDays: 1,
          dueAt: "2020-03-30T21:59:59.999Z",
          recipients: [{ userId: "u1", firstName: "Ada", lastName: null }],
        },
        {
          leadDays: 30,
          dueAt: "2099-03-01T21:59:59.999Z",
          recipients: [
            { userId: "u1", firstName: "Ada", lastName: "Lovelace" },
            { userId: "u2", firstName: "Alan", lastName: "Turing" },
          ],
        },
      ],
    });
    expect(html).toContain("1 day before");
    expect(html).toContain(t.reminders.nextRun);
    expect(html).toContain("30 days before");
    expect(html).toContain("Mar 1, 2099");
    expect(html).toContain("Ada Lovelace, Alan Turing");
    expect(html).not.toContain(t.reminders.nonePlanned);
  });

  test("links the previous and next expiration tickets", () => {
    const html = render(
      { sent: [], planned: [] },
      { ...expiration, previousTicketKey: "OPS-41", nextTicketKey: "OPS-87" },
    );
    expect(html).toContain(t.previousTicket);
    expect(html).toContain('href="/ticket/OPS-41"');
    expect(html).toContain(t.nextTicket);
    expect(html).toContain('href="/ticket/OPS-87"');
  });

  test("shows no ticket links on a ticket without a renewal chain", () => {
    const html = render({ sent: [], planned: [] });
    expect(html).not.toContain(t.previousTicket);
    expect(html).not.toContain(t.nextTicket);
  });
});
