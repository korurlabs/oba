import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";
import en from "@/locales/en.json";
import type { CloudflareConnection } from "../schemas";

// The messages, the form, the confirm dialog and the date display are real.
// The hooks are fixed values, so each render shows one state of the page.
type ListResult = {
  data?: { data: CloudflareConnection[] };
  isLoading: boolean;
  isError: boolean;
  refetch: () => void;
};

let list: ListResult;
let creating: boolean;

const actualHooks = { ...(await import("../hooks/use-cloudflare-connections")) };
const idle = { isPending: false, mutate: () => undefined };

mock.module("../hooks/use-cloudflare-connections", () => ({
  ...actualHooks,
  useCloudflareConnections: () => list,
  useCreateCloudflareConnection: () => ({ isPending: creating, mutate: () => undefined }),
  useUpdateCloudflareConnection: () => idle,
  useDeleteCloudflareConnection: () => idle,
}));

afterAll(() => {
  mock.module("../hooks/use-cloudflare-connections", () => actualHooks);
});

const { CloudflareConnectionTab } = await import("./cloudflare-connection-tab");

const texts = en.integrations.cloudflare;
const AUD = "4714c1358e65fe4b408ad6d432a5f878f08194bdb4752441fd56faefa9b2b6f2";

function withConnection(overrides: Partial<CloudflareConnection> = {}): ListResult {
  const connection: CloudflareConnection = {
    id: "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b",
    teamDomain: "korur.cloudflareaccess.com",
    audTag: AUD,
    version: 0,
    createdAt: "2026-12-20T03:00:00Z",
    updatedAt: "2026-12-24T09:30:00Z",
    ...overrides,
  };
  return { data: { data: [connection] }, isLoading: false, isError: false, refetch: () => {} };
}

/** The text as the static markup escapes it. */
function escaped(text: string): string {
  return text.replaceAll("'", "&#x27;").replaceAll(">", "&gt;");
}

function render(timeZone = "UTC"): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone={timeZone}>
      <CloudflareConnectionTab organizationId="org-1" />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  list = { data: { data: [] }, isLoading: false, isError: false, refetch: () => undefined };
  creating = false;
});

describe("CloudflareConnectionTab: not connected", () => {
  test("explains the setup in Cloudflare Zero Trust and offers the connect form", () => {
    const html = render();

    for (const step of Object.values(texts.setup)) {
      expect(html).toContain(escaped(step));
    }
    expect(html).toContain(texts.teamDomainLabel);
    expect(html).toContain(texts.audTagLabel);
    expect(html).toContain(texts.connect);
    expect(html).not.toContain(texts.edit);
    expect(html).not.toContain(texts.deleteConnection);
  });

  test("while connecting the button says so and waits", () => {
    creating = true;
    const html = render();

    expect(html).toContain(texts.saving);
    expect(html).toMatch(/<button[^>]*type="submit"[^>]*disabled=""/);
  });

  test("shows the loading state, then an error with a retry when the list failed", () => {
    list = { isLoading: true, isError: false, refetch: () => undefined };
    expect(render()).toContain(texts.loading);

    list = { isLoading: false, isError: true, refetch: () => undefined };
    const html = render();
    expect(html).toContain(en.errors.somethingWentWrong);
    expect(html).not.toContain(texts.connect);
  });
});

describe("CloudflareConnectionTab: connected", () => {
  test("shows the team domain and AUD tag in mono, with edit and delete", () => {
    list = withConnection();
    const html = render();

    expect(html).toContain('<dd class="font-mono break-all">korur.cloudflareaccess.com</dd>');
    expect(html).toContain(`<dd class="font-mono break-all">${AUD}</dd>`);
    expect(html).toContain(texts.edit);
    expect(html).toContain(texts.deleteConnection);
    expect(html).not.toContain(escaped(texts.setup.application));
  });

  test("shows when it was made and changed in the viewer's time zone", () => {
    list = withConnection();

    // 03:00 UTC on 20 December is still 19 December in Los Angeles.
    expect(render("UTC")).toContain("Dec 20, 2026");
    const losAngeles = render("America/Los_Angeles");
    expect(losAngeles).toContain("Dec 19, 2026");
    expect(losAngeles).not.toContain("Dec 20, 2026");
  });
});
