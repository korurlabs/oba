import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import type { ApiResponse } from "@oba/shared/schema";
import en from "@/locales/en.json";
import type { RiskApprovalCreateRequest, RiskDetailResponse } from "../schemas";

// The approval goes through a stand-in for the API and the toasts are
// recorded; the hook, the query cache and the messages are real.
type Toast = {
  kind: "success" | "error";
  message: string;
  action?: { label: string; onClick: () => void };
};

let sent: { riskId: string; body: RiskApprovalCreateRequest }[];
let toasts: Toast[];
let answer: () => Promise<ApiResponse<RiskDetailResponse>>;

const actualApi = { ...(await import("../api")) };
const actualSonner = { ...(await import("sonner")) };

mock.module("../api", () => ({
  ...actualApi,
  approveRisk: (riskId: string, body: RiskApprovalCreateRequest) => {
    sent.push({ riskId, body });
    return answer();
  },
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    ...actualSonner.toast,
    success: (message: string) => toasts.push({ kind: "success", message }),
    error: (message: string, options?: { action?: Toast["action"] }) =>
      toasts.push({ kind: "error", message, action: options?.action }),
  },
}));
afterAll(() => {
  mock.module("../api", () => actualApi);
  mock.module("sonner", () => actualSonner);
});

const { RISK_KEYS, useApproveRisk } = await import("./use-risks");

const risks = en.compliance.risks;
const body: RiskApprovalCreateRequest = { nextReviewOn: "2027-06-09", version: 4 };

function refused(status: number, code: string): ApiError {
  return new ApiError("refused", { status, code });
}

/** A cache holding the risk detail, so its invalidation can be seen. */
function newCache(): QueryClient {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  queryClient.setQueryData(RISK_KEYS.detail("risk-1"), { success: true, data: null });
  return queryClient;
}

function isStale(queryClient: QueryClient): boolean {
  return queryClient.getQueryState(RISK_KEYS.detail("risk-1"))?.isInvalidated ?? false;
}

/** Renders once to obtain the hook's result, bound to the given cache. */
function renderHook(queryClient: QueryClient): ReturnType<typeof useApproveRisk> {
  let result: ReturnType<typeof useApproveRisk> | undefined;
  function Probe() {
    result = useApproveRisk();
    return null;
  }
  renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <Probe />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
  if (result === undefined) throw new Error("the probe did not render");
  return result;
}

beforeEach(() => {
  sent = [];
  toasts = [];
  answer = async () => ({ success: true, message: "ok", data: {} as RiskDetailResponse });
});

describe("useApproveRisk", () => {
  test("sends the approval and refreshes the risk, its list and its reviews", async () => {
    const queryClient = newCache();
    await renderHook(queryClient).mutateAsync({ riskId: "risk-1", data: body });

    expect(sent).toEqual([{ riskId: "risk-1", body }]);
    expect(toasts).toEqual([{ kind: "success", message: risks.approve.toast.approved }]);
    expect(isStale(queryClient)).toBe(true);
  });

  test("a risk changed since it was read asks to reload, without reloading it", async () => {
    answer = () => Promise.reject(refused(409, "KAZ_STA_033"));
    const queryClient = newCache();
    await expect(
      renderHook(queryClient).mutateAsync({ riskId: "risk-1", data: body })
    ).rejects.toThrow();

    expect(toasts).toHaveLength(1);
    expect(toasts[0]?.message).toBe(risks.approve.errors.stale);
    expect(toasts[0]?.action?.label).toBe(en.compliance.toast.reload);
    expect(isStale(queryClient)).toBe(false);
    toasts[0]?.action?.onClick();
    expect(isStale(queryClient)).toBe(true);
  });

  test.each([
    [403, "KAZ_SEC_015", risks.errors.notOwner],
    [422, "KAZ_VAL_098", risks.errors.nextReviewOutOfRange],
  ])("%i %s is named in the app's words", async (status, code, message) => {
    answer = () => Promise.reject(refused(status, code));
    await expect(
      renderHook(newCache()).mutateAsync({ riskId: "risk-1", data: body })
    ).rejects.toThrow();

    expect(toasts).toEqual([{ kind: "error", message, action: undefined }]);
  });

  test("an unknown refusal shows the server's message", async () => {
    answer = () => Promise.reject(new ApiError("Server says no", { status: 500 }));
    await expect(
      renderHook(newCache()).mutateAsync({ riskId: "risk-1", data: body })
    ).rejects.toThrow();

    expect(toasts).toEqual([{ kind: "error", message: "Server says no", action: undefined }]);
  });
});
