import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import appEn from "@/locales/en.json";
import { APP_SETTING_KEYS } from "./query-keys";

// The API module and the toasts are recorders; the hooks, the query cache and
// the messages are real.
let updateOutcome: "ok" | "refused" | "silent";
let toasts: { kind: string; message: string }[];
let requested: string[];
let complianceRequested: string[];

const actualApi = { ...(await import("../api")) };
const actualSonner = { ...(await import("sonner")) };

mock.module("../api", () => ({
  ...actualApi,
  getKazanSettings: async (organizationId: string) => {
    requested.push(organizationId);
    return { success: true, data: { vulnerabilityKeyPrefix: "KVE" } };
  },
  updateKazanSettings: async (
    _organizationId: string,
    body: { vulnerabilityKeyPrefix: string }
  ) => {
    if (updateOutcome === "refused") {
      throw new ApiError("The prefix is taken.", { status: 422, code: "GEN_VAL_001" });
    }
    if (updateOutcome === "silent") throw new ApiError("", { status: 500 });
    return { success: true, data: body };
  },
  getComplianceSettings: async (organizationId: string) => {
    complianceRequested.push(organizationId);
    return { success: true, data: { controlKeyPrefix: "KCTL" } };
  },
  updateComplianceSettings: async (_organizationId: string, body: { controlKeyPrefix: string }) => {
    if (updateOutcome === "refused") {
      throw new ApiError("The prefix is invalid.", { status: 422, code: "GEN_VAL_001" });
    }
    if (updateOutcome === "silent") throw new ApiError("", { status: 500 });
    return { success: true, data: body };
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

const {
  useComplianceSettings,
  useKazanSettings,
  useUpdateComplianceSettings,
  useUpdateKazanSettings,
} = await import("./use-kazan-settings");

let client: QueryClient;
let update: ReturnType<typeof useUpdateKazanSettings>;
let read: ReturnType<typeof useKazanSettings>;
let updateCompliance: ReturnType<typeof useUpdateComplianceSettings>;
let readCompliance: ReturnType<typeof useComplianceSettings>;

function Probe({ canOpen }: { canOpen: boolean }) {
  read = useKazanSettings("org-1", canOpen);
  update = useUpdateKazanSettings("org-1");
  readCompliance = useComplianceSettings("org-1", canOpen);
  updateCompliance = useUpdateComplianceSettings("org-1");
  return null;
}

async function mount(canOpen = true) {
  return renderLive(
    <NextIntlClientProvider locale="en" messages={appEn} timeZone="UTC">
      <QueryClientProvider client={client}>
        <Probe canOpen={canOpen} />
      </QueryClientProvider>
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  updateOutcome = "ok";
  toasts = [];
  requested = [];
  complianceRequested = [];
});

afterEach(cleanup);

describe("useKazanSettings", () => {
  test("loads the settings of the organization", async () => {
    const screen = await mount();
    await screen.settle();
    expect(requested).toEqual(["org-1"]);
    expect(read.data?.data?.vulnerabilityKeyPrefix).toBe("KVE");
  });

  test("sends no request when the viewer cannot open Kazan", async () => {
    const screen = await mount(false);
    await screen.settle();
    expect(requested).toEqual([]);
  });
});

describe("useUpdateKazanSettings", () => {
  test("toasts success and puts the answer in the cache", async () => {
    const screen = await mount(false);
    await screen.act(async () => {
      update.mutate({ vulnerabilityKeyPrefix: "KSE" });
    });
    await screen.settle();
    expect(toasts).toEqual([{ kind: "success", message: appEn.appSettings.kazan.updateSuccess }]);
    expect(client.getQueryData(APP_SETTING_KEYS.kazan("org-1"))).toEqual({
      success: true,
      data: { vulnerabilityKeyPrefix: "KSE" },
    });
  });

  test("toasts the server's message when the update is refused", async () => {
    updateOutcome = "refused";
    const screen = await mount(false);
    await screen.act(async () => {
      update.mutate({ vulnerabilityKeyPrefix: "KSE" });
    });
    await screen.settle();
    expect(toasts).toEqual([{ kind: "error", message: "The prefix is taken." }]);
  });

  test("toasts the fallback text when the error has no message", async () => {
    updateOutcome = "silent";
    const screen = await mount(false);
    await screen.act(async () => {
      update.mutate({ vulnerabilityKeyPrefix: "KSE" });
    });
    await screen.settle();
    expect(toasts).toEqual([{ kind: "error", message: appEn.appSettings.kazan.updateError }]);
  });
});

describe("useComplianceSettings", () => {
  test("loads the compliance settings of the organization", async () => {
    const screen = await mount();
    await screen.settle();
    expect(complianceRequested).toEqual(["org-1"]);
    expect(readCompliance.data?.data?.controlKeyPrefix).toBe("KCTL");
  });

  test("sends no request when the viewer cannot open Kazan", async () => {
    const screen = await mount(false);
    await screen.settle();
    expect(complianceRequested).toEqual([]);
  });
});

describe("useUpdateComplianceSettings", () => {
  test("toasts success and puts the answer in its own cache entry", async () => {
    const screen = await mount(false);
    await screen.act(async () => {
      updateCompliance.mutate({ controlKeyPrefix: "CTL" });
    });
    await screen.settle();
    expect(toasts).toEqual([{ kind: "success", message: appEn.appSettings.kazan.updateSuccess }]);
    expect(client.getQueryData(APP_SETTING_KEYS.kazanCompliance("org-1"))).toEqual({
      success: true,
      data: { controlKeyPrefix: "CTL" },
    });
    expect(client.getQueryData(APP_SETTING_KEYS.kazan("org-1"))).toBeUndefined();
  });

  test("toasts the server's message when the update is refused", async () => {
    updateOutcome = "refused";
    const screen = await mount(false);
    await screen.act(async () => {
      updateCompliance.mutate({ controlKeyPrefix: "CTL" });
    });
    await screen.settle();
    expect(toasts).toEqual([{ kind: "error", message: "The prefix is invalid." }]);
  });

  test("toasts the fallback text when the error has no message", async () => {
    updateOutcome = "silent";
    const screen = await mount(false);
    await screen.act(async () => {
      updateCompliance.mutate({ controlKeyPrefix: "CTL" });
    });
    await screen.settle();
    expect(toasts).toEqual([{ kind: "error", message: appEn.appSettings.kazan.updateError }]);
  });
});
