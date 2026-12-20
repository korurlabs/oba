import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";
import en from "@/locales/en.json";
import type { AppleConnection } from "@/features/integrations/schemas";
import { AppleCredentialBannerContent } from "./apple-credential-banner";

// The messages, the alert and the date display are real; the connection is a fixed value.
const NOW = new Date("2026-12-20T09:00:00Z");

const connection: AppleConnection = {
  id: "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b",
  status: "CONNECTED",
  lastError: null,
  lastVerifiedAt: null,
  deviceCaNotAfter: "2036-12-20T09:00:00Z",
  profileSigningNotAfter: "2031-12-20T09:00:00Z",
  filevaultEscrowNotAfter: "2036-12-20T09:00:00Z",
  abmCertificateNotAfter: "2031-12-20T09:00:00Z",
  abmTokenNotAfter: "2027-12-20T09:00:00Z",
  apnsCertificateNotAfter: "2027-12-20T09:00:00Z",
  apnsTopic: null,
  apnsRenewalPending: false,
  createdAt: "2026-12-01T09:00:00Z",
  updatedAt: "2026-12-01T09:00:00Z",
};

function render(value: AppleConnection) {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <AppleCredentialBannerContent connection={value} now={NOW} />
    </NextIntlClientProvider>
  );
}

describe("AppleCredentialBannerContent", () => {
  test("shows nothing while every credential lasts beyond 30 days", () => {
    expect(render(connection)).toBe("");
  });

  test("warns that the push certificate ends soon, with a link to renew it", () => {
    const html = render({ ...connection, apnsCertificateNotAfter: "2027-01-10T09:00:00Z" });
    expect(html).toContain("An Apple credential ends soon");
    expect(html).toContain("Push certificate ends on");
    expect(html).toContain('href="/integrations/apple"');
  });

  test("says a credential has ended once its end has passed", () => {
    const html = render({ ...connection, abmTokenNotAfter: "2026-12-19T09:00:00Z" });
    expect(html).toContain("An Apple credential has ended");
    expect(html).toContain("Server token ended on");
  });
});
