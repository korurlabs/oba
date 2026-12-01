import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import type { ApiResponse } from "@oba/shared/schema";
import en from "@/locales/en.json";
import { TICKET_KEYS } from "@/features/tickets/hooks/query-keys";
import type { AgentReviewSendRequest, AgentReviewSendResponse, AgentWorkResponse } from "../schemas";

// "Send review" goes through a stand-in for its endpoint and the toast is
// recorded; the hook, the query cache and the messages are real.
const ORGANIZATION_ID = "org-1";
const BOARD_ID = "board-1";
const TICKET_ID = "ticket-1";
const HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";

let sent: AgentReviewSendRequest[];
let answer: () => Promise<ApiResponse<AgentReviewSendResponse>>;
let toasts: { kind: "success" | "error"; message: string }[];

const actualApi = { ...(await import("../api")) };
const actualChatMessages = { ...(await import("@/features/chat/hooks/use-chat-messages")) };
const actualSonner = { ...(await import("sonner")) };

mock.module("../api", () => ({
  ...actualApi,
  sendAgentReview: (_boardId: string, _ticketId: string, request: AgentReviewSendRequest) => {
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

const { AGENT_WORK_KEYS, useSendAgentReview } = await import("./use-agent-work");

const workKey = AGENT_WORK_KEYS.detail(ORGANIZATION_ID, BOARD_ID, TICKET_ID);
const ticketKey = TICKET_KEYS.detail(BOARD_ID, TICKET_ID);
const request: AgentReviewSendRequest = {
  comments: [
    { kind: "REVIEW", id: 40 },
    { kind: "ISSUE_COMMENT", id: 40 },
  ],
  heldHeadSha: HEAD_SHA,
};

function work(): AgentWorkResponse {
  return { runs: [], plans: [], pullRequest: null, reviewComments: [], callerCanDecide: false, reviewCommentsUnavailable: false };
}

/** Renders once to obtain the mutation, bound to a cache holding the agent work and the ticket. */
function sendWith(queryClient: QueryClient) {
  let result: ReturnType<typeof useSendAgentReview> | undefined;
  function Probe() {
    result = useSendAgentReview(BOARD_ID, TICKET_ID);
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

function cacheWithWork(): QueryClient {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  queryClient.setQueryData(workKey, work());
  queryClient.setQueryData(ticketKey, { id: TICKET_ID });
  return queryClient;
}

beforeEach(() => {
  sent = [];
  toasts = [];
  answer = async () => ({ success: true, message: "created", data: { fixPending: false, run: null, commentCount: 2 } });
});

describe("useSendAgentReview", () => {
  test("sends the comments by kind and ID with the held head, toasts and reads the agent work and the ticket again", async () => {
    const queryClient = cacheWithWork();
    await sendWith(queryClient).mutateAsync(request);

    expect(sent).toEqual([request]);
    expect(toasts).toEqual([{ kind: "success", message: en.agentWork.messages.reviewSent }]);
    expect(queryClient.getQueryState(workKey)?.isInvalidated).toBe(true);
    expect(queryClient.getQueryState(ticketKey)?.isInvalidated).toBe(true);
  });

  test.each([
    ["the run is held on another head than the send names", "KAZ_STA_045"],
    ["another send queued a fix run while the comments were read", "KAZ_STA_046"],
  ])("a refusal because %s reads the agent work again and leaves the words to the dialog", async (_name, code) => {
    const queryClient = cacheWithWork();
    answer = () => Promise.reject(new ApiError("Conflict", { status: 409, code }));

    await expect(sendWith(queryClient).mutateAsync(request)).rejects.toBeInstanceOf(ApiError);

    expect(sent).toEqual([request]);
    expect(toasts).toEqual([]);
    expect(queryClient.getQueryState(workKey)?.isInvalidated).toBe(true);
  });
});
