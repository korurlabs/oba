import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";
import en from "@/locales/en.json";
import type { AppleConnection } from "../schemas";

// The messages and the date display are real; the download and upload hooks
// are fixed values, so each render shows one state of the step.
let downloading: boolean;
let uploading: boolean;

const actualHooks = { ...(await import("../hooks/use-apple-connections")) };

mock.module("../hooks/use-apple-connections", () => ({
  ...actualHooks,
  useDownloadAbmCertificate: () => ({ isPending: downloading, mutate: () => undefined }),
  useUploadAbmToken: () => ({ isPending: uploading, mutate: () => undefined }),
}));

afterAll(() => {
  mock.module("../hooks/use-apple-connections", () => actualHooks);
});

const { AppleBusinessStep } = await import("./apple-business-step");

const texts = en.integrations.apple.business;

const connection: AppleConnection = {
  id: "c0a80101-0000-4000-8000-000000000001",
  status: "PENDING",
  lastError: null,
  lastVerifiedAt: null,
  deviceCaNotAfter: "2046-12-20T09:30:00Z",
  profileSigningNotAfter: "2031-12-20T09:30:00Z",
  filevaultEscrowNotAfter: "2046-12-20T09:30:00Z",
  abmCertificateNotAfter: "2031-12-20T09:30:00Z",
  abmTokenNotAfter: null,
  apnsCertificateNotAfter: null,
  apnsTopic: null,
  apnsRenewalPending: false,
  createdAt: "2026-12-20T09:30:00Z",
  updatedAt: "2026-12-20T09:30:00Z",
};

function render(target: AppleConnection = connection): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <AppleBusinessStep organizationId="org-1" connection={target} />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  downloading = false;
  uploading = false;
});

describe("AppleBusinessStep", () => {
  test("offers the certificate download and the token upload, in that order", () => {
    const html = render();

    const download = html.indexOf(texts.download);
    const upload = html.indexOf(texts.upload);
    expect(download).toBeGreaterThan(-1);
    expect(upload).toBeGreaterThan(download);
    expect(html).toContain(texts.noToken);
    expect(html).toContain('accept=".p7m"');
    expect(html).not.toContain(texts.renewHint);
  });

  test("with a token it shows the expiry and offers the renewal", () => {
    const html = render({ ...connection, abmTokenNotAfter: "2027-12-20T09:30:00Z" });

    expect(html).toContain("The current token expires on Dec 20, 2027.");
    expect(html).toContain(texts.renew);
    expect(html).toContain(texts.renewHint);
    expect(html).not.toContain(texts.noToken);
  });

  test("a running download or upload says so and blocks a second one", () => {
    downloading = true;
    uploading = true;
    const html = render();

    expect(html).toContain(texts.downloading);
    expect(html).toContain(texts.uploading);
    expect(html).toMatch(/<input[^>]*type="file"[^>]*disabled=""/);
    expect(html).toMatch(/<button[^>]*disabled=""/);
  });
});
