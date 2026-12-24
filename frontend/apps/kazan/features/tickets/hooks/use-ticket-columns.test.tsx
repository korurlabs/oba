import { describe, expect, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import { ExpirationTypeBadge } from "../components/expiration-type-badge";
import { ExpiresAtLabel } from "../components/expires-at-label";
import { useTicketColumnToggleItems } from "./use-ticket-column-toggle-items";

// The column hook, the cells and the messages are real.
function render(children: ReactNode): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {children}
    </NextIntlClientProvider>,
  );
}

function ColumnIds({ showExpiration }: { showExpiration: boolean }) {
  const items = useTicketColumnToggleItems({ showExpiration });
  return <>{items.map((item) => `${item.id}=${item.header}`).join("|")}</>;
}

const table = en.ticket.table;

describe("ticket columns on the Expirations page", () => {
  test("add Expiration type and Expires right after Type", () => {
    const ids = render(<ColumnIds showExpiration />).split("|");
    expect(ids.slice(0, 5)).toEqual([
      `key=${table.key}`,
      `type=${table.type}`,
      `expirationType=${table.expirationType}`,
      `expiresAt=${table.expiresAt}`,
      `title=${table.title}`,
    ]);
  });

  test("are left out of every other ticket table", () => {
    const html = render(<ColumnIds showExpiration={false} />);
    expect(html).not.toContain("expirationType=");
    expect(html).not.toContain("expiresAt=");
  });

  test("name the expiration type", () => {
    expect(render(<ExpirationTypeBadge expirationType="CERTIFICATE" />)).toContain(
      en.ticket.expiration.types.CERTIFICATE,
    );
  });

  test("show a future expiry as the viewer's day, not marked expired", () => {
    const html = render(<ExpiresAtLabel expiresAt="2099-03-31T21:59:59.999Z" />);
    expect(html).toContain("Mar 31, 2099");
    expect(html).not.toContain(en.ticket.expiration.expired);
    expect(html).not.toContain("text-red-600");
  });

  test("mark a past expiry as expired in red", () => {
    const html = render(<ExpiresAtLabel expiresAt="2020-03-31T21:59:59.999Z" />);
    expect(html).toContain("Mar 31, 2020");
    expect(html).toContain(en.ticket.expiration.expired);
    expect(html).toContain("text-red-600");
  });
});
