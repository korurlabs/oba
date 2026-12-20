import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";
import en from "@/locales/en.json";
import type { AppleConnection } from "../schemas";

// The messages and the date display are real; the request download and the
// certificate upload are fixed values, so each render shows one state of the step.
let downloading: boolean;
let uploading: boolean;

const actualHooks = { ...(await import("../hooks/use-apple-connections")) };

mock.module("../hooks/use-apple-connections", () => ({
  ...actualHooks,
  useDownloadApnsRequest: () => ({ isPending: downloading, mutate: () => undefined }),
  useUploadApnsCertificate: () => ({ isPending: uploading, mutate: () => undefined }),
}));

afterAll(() => {
  mock.module("../hooks/use-apple-connections", () => actualHooks);
});

const { ApplePushStep } = await import("./apple-push-step");

const texts = en.integrations.apple.push;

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

const renewal: AppleConnection = {
  ...connection,
  status: "CONNECTED",
  apnsCertificateNotAfter: "2027-12-20T09:30:00Z",
  apnsTopic: "com.apple.mgmt.External.example",
};

function render(target: AppleConnection = connection): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ApplePushStep organizationId="org-1" connection={target} />
    </NextIntlClientProvider>
  );
}

function fileInput(html: string): string {
  return html.match(/<input[^>]*type="file"[^>]*>/)?.[0] ?? "";
}

beforeEach(() => {
  downloading = false;
  uploading = false;
});

describe("ApplePushStep: first certificate", () => {
  test("offers the request download, the portal link and the upload, in that order", () => {
    const html = render();

    const download = html.indexOf(texts.download);
    const portal = html.indexOf(texts.portalStep.replaceAll("'", "&#x27;"));
    const upload = html.indexOf(texts.upload);
    expect(download).toBeGreaterThan(-1);
    expect(portal).toBeGreaterThan(download);
    expect(upload).toBeGreaterThan(portal);
    expect(html).not.toContain(texts.sameAccountTitle);
  });

  test("the portal link opens identity.apple.com in a new tab without a referrer", () => {
    const link = render().match(/<a [^>]*>/)?.[0] ?? "";

    expect(link).toContain('href="https://identity.apple.com"');
    expect(link).toContain('target="_blank"');
    expect(link).toContain('rel="noopener noreferrer"');
  });

  test("without a waiting request the upload is closed and says why", () => {
    const html = render();

    expect(html).toContain(texts.noRequest);
    expect(fileInput(html)).toContain('disabled=""');
  });

  test("with a waiting request the PEM upload is open", () => {
    const html = render({ ...connection, apnsRenewalPending: true });

    expect(html).toContain(texts.requestPending);
    expect(fileInput(html)).toContain('accept=".pem"');
    expect(fileInput(html)).not.toContain("disabled");
  });
});

describe("ApplePushStep: renewal", () => {
  test("warns that the same Apple Account must renew the certificate", () => {
    const html = render(renewal);

    expect(html).toContain(texts.sameAccountTitle);
    expect(html).toContain(texts.sameAccountDescription);
    expect(html).toContain(texts.renew);
    expect(html).toContain(texts.portalRenewStep);
  });

  test("shows the active certificate's expiry and topic", () => {
    expect(render(renewal)).toContain(
      "The current push certificate expires on Dec 20, 2027. Topic: com.apple.mgmt.External.example."
    );
  });
});

describe("ApplePushStep: running actions", () => {
  test("a running download or upload says so and blocks a second one", () => {
    downloading = true;
    uploading = true;
    const html = render({ ...connection, apnsRenewalPending: true });

    expect(html).toContain(texts.downloading);
    expect(html).toContain(texts.uploading);
    expect(fileInput(html)).toContain('disabled=""');
    expect(html).toMatch(/<button[^>]*disabled=""/);
  });
});
