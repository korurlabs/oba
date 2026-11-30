import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import type { ApiResponse } from "@oba/shared/schema";
import en from "@/locales/en.json";
import type {
  PullRequestApprovalRequest,
  PullRequestApprovalResponse,
  PullRequestApprovalViewResponse,
} from "../schemas";

// The approval goes through a stand-in for `POST /kazan/pull-request-approvals`
// and the toast is recorded; the hook, the query cache and the messages are
// real.
const ORGANIZATION_ID = "org-1";
const HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
const OTHER_SHA = "fedcba9876543210fedcba9876543210fedcba98";

let sent: PullRequestApprovalRequest[];
let answer: () => Promise<ApiResponse<PullRequestApprovalResponse>>;
let toasts: { kind: "success" | "error"; message: string }[];

const actualApi = { ...(await import("../api")) };
const actualChatMessages = { ...(await import("@/features/chat/hooks/use-chat-messages")) };
const actualSonner = { ...(await import("sonner")) };

mock.module("../api", () => ({
  ...actualApi,
  approvePullRequest: (request: PullRequestApprovalRequest) => {
    sent.push(request);
    return answer();
  },
}));
mock.module("@/features/chat/hooks/use-chat-messages", () => ({
  ...actualChatMessages,
  useChatOrganizationId: () => ORGANIZATION_ID,
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    ...actualSonner.toast,
    success: (message: string) => toasts.push({ kind: "success", message }),
    error: (message: string) => toasts.push({ kind: "error", message }),
  },
}));
afterAll(() => {
  mock.module("../api", () => actualApi);
  mock.module("@/features/chat/hooks/use-chat-messages", () => actualChatMessages);
  mock.module("sonner", () => actualSonner);
});

const { PULL_REQUEST_APPROVAL_KEYS, useApprovePullRequest, withApproval } = await import(
  "./use-pull-request-approvals"
);

const viewKey = PULL_REQUEST_APPROVAL_KEYS.view(ORGANIZATION_ID, "acme/api", 42);
const request: PullRequestApprovalRequest = { repository: "acme/api", number: 42, headSha: HEAD_SHA };

function makeView(overrides: Partial<PullRequestApprovalViewResponse> = {}): PullRequestApprovalViewResponse {
  return {
    repositoryFullName: "acme/api",
    number: 42,
    headSha: HEAD_SHA,
    authorLogin: "octo-author",
    pusherLogins: ["octo-author"],
    commitAuthorLogins: ["octo-author"],
    warnings: [],
    changedFilesComplete: true,
    linkedTicketKey: null,
    approval: null,
    canApprove: true,
    reason: null,
    ...overrides,
  };
}

function makeApproval(overrides: Partial<PullRequestApprovalResponse> = {}): PullRequestApprovalResponse {
  return {
    id: "a1",
    repositoryFullName: "acme/api",
    number: 42,
    headSha: HEAD_SHA,
    checkRunId: 99,
    warnings: [],
    approvedAt: "2026-11-30T09:15:00Z",
    approvedById: "u1",
    approvedByFirstName: "Ada",
    approvedByLastName: "Lovelace",
    ...overrides,
  };
}

/** Renders once to obtain the mutation, bound to a cache holding the view. */
function approveWith(queryClient: QueryClient) {
  let result: ReturnType<typeof useApprovePullRequest> | undefined;
  function Probe() {
    result = useApprovePullRequest();
    return null;
  }
  renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <Probe />
      </NextIntlClientProvider>
    </QueryClientProvider>,
  );
  if (!result) throw new Error("the probe did not render");
  return result;
}

function cacheWithView(): QueryClient {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  queryClient.setQueryData(viewKey, makeView());
  return queryClient;
}

beforeEach(() => {
  sent = [];
  toasts = [];
  answer = async () => ({ success: true, message: "created", data: makeApproval() });
});

describe("useApprovePullRequest", () => {
  test("a successful approval shows the approval at once and reads the view again", async () => {
    const queryClient = cacheWithView();
    await approveWith(queryClient).mutateAsync(request);

    expect(sent).toEqual([request]);
    expect(toasts).toEqual([{ kind: "success", message: en.pullRequestApprovals.messages.approved }]);
    const view = queryClient.getQueryData<PullRequestApprovalViewResponse>(viewKey);
    expect(view?.approval?.checkRunId).toBe(99);
    expect(view?.canApprove).toBe(false);
    expect(view?.reason).toBe("ALREADY_APPROVED");
    expect(queryClient.getQueryState(viewKey)?.isInvalidated).toBe(true);
  });

  test("a refused approval reads the view again and leaves the words to the panel", async () => {
    const queryClient = cacheWithView();
    answer = () => Promise.reject(new ApiError("Conflict", { status: 409, code: "GEN_STA_001" }));

    await expect(approveWith(queryClient).mutateAsync(request)).rejects.toBeInstanceOf(ApiError);

    expect(toasts).toEqual([]);
    expect(queryClient.getQueryData<PullRequestApprovalViewResponse>(viewKey)?.canApprove).toBe(true);
    expect(queryClient.getQueryState(viewKey)?.isInvalidated).toBe(true);
  });
});

describe("withApproval", () => {
  test("marks the head approved by a confirmed approval of it", () => {
    const approval = makeApproval();
    expect(withApproval(makeView(), approval)).toEqual(
      makeView({ approval, canApprove: false, reason: "ALREADY_APPROVED" }),
    );
  });

  test("leaves the view to the refetch for an unconfirmed approval or another head", () => {
    const view = makeView();
    expect(withApproval(view, makeApproval({ checkRunId: null }))).toBe(view);
    expect(withApproval(view, makeApproval({ headSha: OTHER_SHA }))).toBe(view);
  });
});
