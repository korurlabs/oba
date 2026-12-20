import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";
import en from "@/locales/en.json";
import type { AppleConnection } from "../schemas";

// The messages, the status section, the Apple Business and Apple Push steps,
// the delete section and the date display are real. The hooks are fixed values, so each render shows one state
// of the page.
type ListResult = {
  data?: { data: AppleConnection[] };
  isLoading: boolean;
  isError: boolean;
  refetch: () => void;
};
type MutationResult = { isPending: boolean; mutate: () => void };

let list: ListResult;
let creating: boolean;

const actualHooks = { ...(await import("../hooks/use-apple-connections")) };
const idle: MutationResult = { isPending: false, mutate: () => undefined };

mock.module("../hooks/use-apple-connections", () => ({
  ...actualHooks,
  useAppleConnections: () => list,
  useCreateAppleConnection: () => ({ isPending: creating, mutate: () => undefined }),
  useDownloadAbmCertificate: () => idle,
  useUploadAbmToken: () => idle,
  useDownloadApnsRequest: () => idle,
  useUploadApnsCertificate: () => idle,
  useDeleteAppleConnection: () => idle,
}));

afterAll(() => {
  mock.module("../hooks/use-apple-connections", () => actualHooks);
});

const { AppleConnectionTab } = await import("./apple-connection-tab");

const texts = en.integrations.apple;

function connection(overrides: Partial<AppleConnection> = {}): AppleConnection {
  return {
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
    ...overrides,
  };
}

function withConnection(value: AppleConnection): ListResult {
  return { data: { data: [value] }, isLoading: false, isError: false, refetch: () => undefined };
}

function render(timeZone = "UTC"): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone={timeZone}>
      <AppleConnectionTab organizationId="org-1" />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  list = { data: { data: [] }, isLoading: false, isError: false, refetch: () => undefined };
  creating = false;
});

describe("AppleConnectionTab: create step", () => {
  test("without a connection it offers to create one", () => {
    const html = render();

    expect(html).toContain(texts.emptyTitle);
    expect(html).toContain(texts.create);
    expect(html).not.toContain(texts.business.download);
    expect(html).not.toContain(texts.push.download);
    expect(html).not.toContain(texts.delete.delete);
  });

  test("while the connection is created the button says so and waits", () => {
    creating = true;
    const html = render();

    expect(html).toContain(texts.creating);
    expect(html).toMatch(/<button[^>]*disabled=""/);
  });

  test("shows the loading state, then an error with a retry when the list failed", () => {
    list = { isLoading: true, isError: false, refetch: () => undefined };
    expect(render()).toContain(texts.loading);

    list = { isLoading: false, isError: true, refetch: () => undefined };
    const html = render();
    expect(html).toContain(en.errors.somethingWentWrong);
    expect(html).not.toContain(texts.create);
  });
});

describe("AppleConnectionTab: status", () => {
  test("a new connection is pending, never checked, with nothing uploaded", () => {
    list = withConnection(connection());
    const html = render();

    expect(html).toContain(`<dd>${texts.statuses.PENDING}</dd>`);
    expect(html).toContain(`<dd>${texts.never}</dd>`);
    expect(html).toContain(texts.noError);
    expect(html).toContain(texts.expiries.abmTokenNotAfter);
    expect(html).toContain(`<dd>${texts.notUploaded}</dd>`);
    expect(html).toContain(texts.business.title);
  });

  test("a connection shows the steps in setup order, with delete last", () => {
    list = withConnection(connection());
    const html = render();

    const business = html.indexOf(texts.business.title);
    const push = html.indexOf(texts.push.title);
    const remove = html.indexOf(texts.delete.title);
    expect(business).toBeGreaterThan(-1);
    expect(push).toBeGreaterThan(business);
    expect(remove).toBeGreaterThan(push);
  });

  test("a failed check explains its known code and names an unknown one", () => {
    list = withConnection(connection({ status: "FAILING", lastError: "APL_UPS_002" }));
    expect(render()).toContain(texts.errors.APL_UPS_002);

    list = withConnection(connection({ status: "FAILING", lastError: "APL_UPS_099" }));
    expect(render()).toContain("The check failed with error APL_UPS_099.");
  });

  test("expiries are shown on the viewer's calendar day", () => {
    // 03:00 UTC on 20 December is still 19 December in Los Angeles.
    list = withConnection(connection({ abmTokenNotAfter: "2027-12-20T03:00:00Z" }));

    expect(render("Pacific/Auckland")).toContain("Dec 20, 2027");
    const losAngeles = render("America/Los_Angeles");
    expect(losAngeles).toContain("Dec 19, 2027");
    expect(losAngeles).not.toContain("Dec 20, 2027");
  });
});
