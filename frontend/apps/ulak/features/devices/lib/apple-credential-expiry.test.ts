import { describe, expect, test } from "bun:test";
import type { AppleConnection } from "@/features/integrations/schemas";
import { findEndingAppleCredentials } from "./apple-credential-expiry";

const NOW = new Date("2026-12-20T09:00:00Z");

function connectionWith(overrides: Partial<AppleConnection>): AppleConnection {
  return {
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
    ...overrides,
  };
}

describe("findEndingAppleCredentials", () => {
  test("nothing ends within 30 days, so nothing is listed", () => {
    expect(findEndingAppleCredentials(connectionWith({}), NOW)).toEqual([]);
  });

  test("a credential ending within 30 days is listed as ending", () => {
    const ending = findEndingAppleCredentials(
      connectionWith({ apnsCertificateNotAfter: "2027-01-10T09:00:00Z" }),
      NOW
    );
    expect(ending).toEqual([
      { field: "apnsCertificateNotAfter", notAfter: "2027-01-10T09:00:00Z", ended: false },
    ]);
  });

  test("a credential 31 days away is not listed yet", () => {
    const ending = findEndingAppleCredentials(
      connectionWith({ abmTokenNotAfter: "2027-01-20T09:00:00Z" }),
      NOW
    );
    expect(ending).toEqual([]);
  });

  test("an ended credential is listed as ended", () => {
    const ending = findEndingAppleCredentials(
      connectionWith({ abmTokenNotAfter: "2026-12-19T09:00:00Z" }),
      NOW
    );
    expect(ending).toEqual([
      { field: "abmTokenNotAfter", notAfter: "2026-12-19T09:00:00Z", ended: true },
    ]);
  });

  test("a token or push certificate not uploaded yet is left out", () => {
    const ending = findEndingAppleCredentials(
      connectionWith({ abmTokenNotAfter: null, apnsCertificateNotAfter: null }),
      NOW
    );
    expect(ending).toEqual([]);
  });
});
