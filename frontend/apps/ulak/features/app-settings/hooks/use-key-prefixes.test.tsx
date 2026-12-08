import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import appEn from "@/locales/en.json";
import type { KeySequencePrefix, KeySequencePrefixesUpdateRequest } from "../schemas";
import { APP_SETTING_KEYS } from "./query-keys";

// The API module and the toasts are recorders; the hooks, the query cache and
// the messages are real.
let updateOutcome: "ok" | "refused" | "silent";
let toasts: { kind: string; message: string }[];
let requested: string[];
let sent: KeySequencePrefixesUpdateRequest[];

const saved: KeySequencePrefix[] = [
  { kind: "CONTROL", prefix: "KCTL" },
  { kind: "POLICY", prefix: "KPOL" },
  { kind: "VULNERABILITY", prefix: "KVE" },
];

const actualApi = { ...(await import("../api")) };
const actualSonner = { ...(await import("sonner")) };

mock.module("../api", () => ({
  ...actualApi,
  getKeyPrefixes: async (organizationId: string) => {
    requested.push(organizationId);
    return { success: true, data: saved };
  },
  updateKeyPrefixes: async (_organizationId: string, body: KeySequencePrefixesUpdateRequest) => {
    sent.push(body);
    if (updateOutcome === "refused") {
      throw new ApiError("A key kind is given more than once.", {
        status: 422,
        code: "KSQ_VAL_001",
      });
    }
    if (updateOutcome === "silent") throw new ApiError("", { status: 500 });
    return { success: true, data: [...saved.slice(0, 1), ...body.prefixes] };
  },
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    success: (message: string) => toasts.push({ kind: "success", message }),
    error: (message: string) => toasts.push({ kind: "error", message }),
  },
}));

afterAll(() => {
  mock.module("../api", () => actualApi);
  mock.module("sonner", () => actualSonner);
});

const { useKeyPrefixes, useUpdateKeyPrefixes } = await import("./use-key-prefixes");

let client: QueryClient;
let update: ReturnType<typeof useUpdateKeyPrefixes>;
let read: ReturnType<typeof useKeyPrefixes>;

function Probe({ enabled }: { enabled: boolean }) {
  read = useKeyPrefixes("org-1", enabled);
  update = useUpdateKeyPrefixes("org-1");
  return null;
}

async function mount(enabled = true) {
  return renderLive(
    <NextIntlClientProvider locale="en" messages={appEn} timeZone="UTC">
      <QueryClientProvider client={client}>
        <Probe enabled={enabled} />
      </QueryClientProvider>
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  updateOutcome = "ok";
  toasts = [];
  requested = [];
  sent = [];
});

afterEach(cleanup);

describe("useKeyPrefixes", () => {
  test("loads the prefixes of the organization with one request", async () => {
    const screen = await mount();
    await screen.settle();
    expect(requested).toEqual(["org-1"]);
    expect(read.data?.data).toEqual(saved);
  });

  test("sends no request when not enabled", async () => {
    const screen = await mount(false);
    await screen.settle();
    expect(requested).toEqual([]);
  });
});

describe("useUpdateKeyPrefixes", () => {
  test("sends the body as given, toasts success and puts the answer in the cache", async () => {
    const screen = await mount(false);
    await screen.act(async () => {
      update.mutate({ prefixes: [{ kind: "POLICY", prefix: "POL" }] });
    });
    await screen.settle();
    expect(sent).toEqual([{ prefixes: [{ kind: "POLICY", prefix: "POL" }] }]);
    expect(toasts).toEqual([{ kind: "success", message: appEn.appSettings.kazan.updateSuccess }]);
    expect(client.getQueryData(APP_SETTING_KEYS.keyPrefixes("org-1"))).toEqual({
      success: true,
      data: [
        { kind: "CONTROL", prefix: "KCTL" },
        { kind: "POLICY", prefix: "POL" },
      ],
    });
  });

  test("invalidates the prefixes on success, so a mounted reader asks again", async () => {
    const screen = await mount();
    await screen.settle();
    expect(requested).toEqual(["org-1"]);
    await screen.act(async () => {
      update.mutate({ prefixes: [{ kind: "CONTROL", prefix: "CTL" }] });
    });
    await screen.settle();
    expect(requested).toEqual(["org-1", "org-1"]);
  });

  test("toasts the server's message when a 422 refuses the update", async () => {
    updateOutcome = "refused";
    const screen = await mount(false);
    await screen.act(async () => {
      update.mutate({ prefixes: [{ kind: "POLICY", prefix: "POL" }] });
    });
    await screen.settle();
    expect(toasts).toEqual([{ kind: "error", message: "A key kind is given more than once." }]);
  });

  test("toasts the fallback text when the error has no message", async () => {
    updateOutcome = "silent";
    const screen = await mount(false);
    await screen.act(async () => {
      update.mutate({ prefixes: [{ kind: "POLICY", prefix: "POL" }] });
    });
    await screen.settle();
    expect(toasts).toEqual([{ kind: "error", message: appEn.appSettings.kazan.updateError }]);
  });
});
