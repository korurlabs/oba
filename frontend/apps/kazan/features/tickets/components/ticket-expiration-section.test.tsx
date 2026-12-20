import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { FormProvider, useForm, type Control } from "react-hook-form";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import type { TicketDetailResponse, TicketFormValues } from "../schemas";

// The user is a stand-in whose role a test sets; the asset page comes from a
// query cache filled up front, so no request goes out.
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };

let meRole = "MEMBER";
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

afterAll(() => {
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
});

const { TicketExpirationSection } = await import("./ticket-expiration-section");
const { ASSET_KEYS } = await import("@/features/compliance/hooks/query-keys");
const { assetPickerParams } = await import("@/features/compliance/lib/asset-inventory");
const { ticketExpirationFormValues, expiresAtOfPickedDay, EMPTY_TICKET_EXPIRATION_FORM_VALUES } =
  await import("../lib/ticket-expiration-form");

const t = en.ticket.expiration;
const messages = { ...shared, ...en };

const savedExpiration: NonNullable<TicketDetailResponse["expiration"]> = {
  type: "CERTIFICATE",
  // Saved for 15 March 2027 in this machine's zone, so it reads back as that day.
  expiresAt: expiresAtOfPickedDay(new Date(2027, 2, 15)),
  firstReminderDays: 60,
  renewalMonths: 12,
  assetId: "asset-1",
  assetKey: "KAST-07",
  assetName: "api.korur.com",
  previousTicketId: null,
  previousTicketKey: null,
  nextTicketId: null,
  nextTicketKey: null,
};

function Harness({
  ticket,
  disabled,
  values,
}: {
  ticket: TicketDetailResponse | null;
  disabled: boolean;
  values: Partial<TicketFormValues>;
}) {
  const form = useForm<TicketFormValues>({ defaultValues: { type: "EXPIRATION", ...values } });
  return (
    <FormProvider {...form}>
      <TicketExpirationSection
        control={form.control as unknown as Control<TicketFormValues>}
        ticket={ticket}
        disabled={disabled}
      />
    </FormProvider>
  );
}

function markup(
  ticket: TicketDetailResponse | null,
  options: { disabled?: boolean; role?: string } = {}
): string {
  meRole = options.role ?? "MEMBER";
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, staleTime: Infinity } },
  });
  queryClient.setQueryData(ASSET_KEYS.list(assetPickerParams("", "ACTIVE")), { data: [] });
  const values = ticket ? ticketExpirationFormValues(ticket) : EMPTY_TICKET_EXPIRATION_FORM_VALUES;
  return renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
        <Harness ticket={ticket} disabled={options.disabled ?? false} values={values} />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
}

function expirationTicket(
  expiration: TicketDetailResponse["expiration"]
): TicketDetailResponse {
  return { expiration } as TicketDetailResponse;
}

function inputTag(html: string, name: string): string {
  return html.match(new RegExp(`<input[^>]*name="${name}"[^>]*>`))?.[0] ?? "";
}

describe("TicketExpirationSection", () => {
  test("shows every expiration field under an Expiration heading", () => {
    const html = markup(null);
    for (const label of [t.section, t.type, t.expiresOn, t.firstReminder, t.renewal, t.asset]) {
      expect(html).toContain(label);
    }
    expect(html).toContain(t.typePlaceholder);
    expect(html).toContain(t.expiresOnPlaceholder);
    expect(html).toContain(t.renewalPlaceholder);
    expect(html).toContain(t.assetPlaceholder);
  });

  test("starts the first reminder at 90 days within the server's limits", () => {
    const tag = inputTag(markup(null), "expirationFirstReminderDays");
    expect(tag).toContain('value="90"');
    expect(tag).toContain('min="1"');
    expect(tag).toContain('max="365"');
    const renewal = inputTag(markup(null), "expirationRenewalMonths");
    expect(renewal).toContain('min="1"');
    expect(renewal).toContain('max="120"');
  });

  test("fills a saved expiration, its asset named by key and name", () => {
    const html = markup(expirationTicket(savedExpiration));
    expect(html).toContain("Mar 15, 2027");
    expect(inputTag(html, "expirationFirstReminderDays")).toContain('value="60"');
    expect(inputTag(html, "expirationRenewalMonths")).toContain('value="12"');
    expect(html).toContain("KAST-07 · api.korur.com");
  });

  test("names a removed asset as removed", () => {
    const html = markup(
      expirationTicket({ ...savedExpiration, assetKey: null, assetName: null })
    );
    expect(html).toContain(t.deletedAsset);
  });

  test("hides the asset field from a guest, whom the API refuses the inventory", () => {
    const html = markup(expirationTicket(savedExpiration), { role: "GUEST" });
    expect(html).not.toContain(t.asset);
    expect(html).toContain(t.firstReminder);
  });

  test("disables the inputs of a read-only form", () => {
    const html = markup(expirationTicket(savedExpiration), { disabled: true });
    expect(inputTag(html, "expirationFirstReminderDays")).toMatch(/\sdisabled=""/);
    expect(inputTag(html, "expirationRenewalMonths")).toMatch(/\sdisabled=""/);
  });
});
