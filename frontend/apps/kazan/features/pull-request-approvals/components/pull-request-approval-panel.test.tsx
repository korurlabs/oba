import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { PullRequestApprovalViewResponse } from "../schemas";

// The view the server answered and the state of the approval are stand-ins;
// the panel, the screen, the error words and the messages are real.
const HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
const OTHER_SHA = "fedcba9876543210fedcba9876543210fedcba98";

interface ViewState {
  data: PullRequestApprovalViewResponse | undefined;
  isError: boolean;
  error: Error | null;
  isFetching: boolean;
  refetch: () => Promise<unknown>;
}
interface ApproveState {
  isPending: boolean;
  isError: boolean;
  error: Error | null;
  mutate: (request: unknown) => void;
  reset: () => void;
}

let viewState: ViewState;
let approveState: ApproveState;
let viewRequests: { repository: string | undefined; number: number | undefined }[];

const actualHooks = { ...(await import("../hooks/use-pull-request-approvals")) };
const actualTicketKeyLink = { ...(await import("@/features/tickets/components/ticket-key-link")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

mock.module("../hooks/use-pull-request-approvals", () => ({
  ...actualHooks,
  usePullRequestApprovalView: (repository: string | undefined, number: number | undefined) => {
    viewRequests.push({ repository, number });
    return viewState;
  },
  useApprovePullRequest: () => approveState,
}));
mock.module("@/features/tickets/components/ticket-key-link", () => ({
  ...actualTicketKeyLink,
  TicketKeyLink: ({ ticketKey, children }: { ticketKey: string; children: React.ReactNode }) => (
    <a href={`/ticket/${ticketKey}`}>{children}</a>
  ),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ children, href }: { children: React.ReactNode; href: string }) => <a href={href}>{children}</a>,
  useRouter: () => ({ push: () => undefined, replace: () => undefined }),
}));

afterAll(() => {
  mock.module("../hooks/use-pull-request-approvals", () => actualHooks);
  mock.module("@/features/tickets/components/ticket-key-link", () => actualTicketKeyLink);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { PullRequestApprovalPanel } = await import("./pull-request-approval-panel");
const { PullRequestApprovalScreen } = await import("./pull-request-approval-screen");

const messages = en.pullRequestApprovals;

/** Text as `renderToStaticMarkup` escapes it. */
function escaped(text: string): string {
  return text
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#x27;");
}

function makeView(overrides: Partial<PullRequestApprovalViewResponse> = {}): PullRequestApprovalViewResponse {
  return {
    repositoryFullName: "acme/api",
    number: 42,
    headSha: HEAD_SHA,
    authorLogin: "octo-author",
    pusherLogins: ["octo-author", "octo-pusher"],
    commitAuthorLogins: ["octo-committer"],
    warnings: [],
    changedFilesComplete: true,
    linkedTicketKey: null,
    approval: null,
    canApprove: true,
    reason: null,
    ...overrides,
  };
}

function wrap(node: React.ReactNode): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {node}
    </NextIntlClientProvider>,
  );
}

function panel(): string {
  return wrap(<PullRequestApprovalPanel repository="acme/api" number={42} />);
}

beforeEach(() => {
  viewRequests = [];
  viewState = {
    data: makeView(),
    isError: false,
    error: null,
    isFetching: false,
    refetch: () => Promise.resolve(),
  };
  approveState = {
    isPending: false,
    isError: false,
    error: null,
    mutate: () => undefined,
    reset: () => {
      approveState = { ...approveState, isError: false, error: null };
    },
  };
});

afterEach(cleanup);

describe("PullRequestApprovalPanel facts", () => {
  test("shows the pull request, its author, pushers and commit authors", () => {
    viewState.data = makeView({ linkedTicketKey: "OPS-7" });
    const html = panel();
    expect(viewRequests[0]).toEqual({ repository: "acme/api", number: 42 });
    expect(html).toContain("acme/api #42");
    expect(html).toContain('href="https://github.com/acme/api/pull/42"');
    expect(html).toContain(`title="${HEAD_SHA}"`);
    expect(html).toContain(">0123456<");
    expect(html).toContain('href="/ticket/OPS-7"');
    expect(html).toContain(`<ul aria-label="${messages.pushers}"`);
    for (const login of ["octo-author", "octo-pusher", "octo-committer"]) {
      expect(html).toContain(`>${login}<`);
    }
    expect(html).toContain(`<ul aria-label="${messages.commitAuthors}"`);
    expect(html).toContain(messages.approval.none);
  });

  test("says when no push and no commit author is known", () => {
    viewState.data = makeView({ pusherLogins: [], commitAuthorLogins: [] });
    const html = panel();
    expect(html).toContain(messages.noPushers);
    expect(html).toContain(messages.noCommitAuthors);
  });

  test("lists the changed agent configuration paths as a warning", () => {
    viewState.data = makeView({ warnings: ["AGENTS.md", ".github/copilot-instructions.md"] });
    const html = panel();
    expect(html).toContain(escaped(messages.warnings.title));
    expect(html).toContain(">AGENTS.md<");
    expect(html).toContain(">.github/copilot-instructions.md<");
    expect(html).not.toContain(escaped(messages.warnings.changedFilesIncomplete));
  });

  test("warns when GitHub listed only part of the changed files", () => {
    viewState.data = makeView({ changedFilesComplete: false });
    const html = panel();
    expect(html).toContain(escaped(messages.warnings.changedFilesIncomplete));
    expect(html).not.toContain(escaped(messages.warnings.title));
  });

  test("names the approver of the head", () => {
    viewState.data = makeView({
      canApprove: false,
      reason: "ALREADY_APPROVED",
      approval: {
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
      },
    });
    const html = panel();
    expect(html).toContain("Approved by Ada Lovelace on Nov 30, 2026");
    expect(html).toContain(escaped(messages.reasons.ALREADY_APPROVED));
    expect(html).not.toContain(messages.approve);
  });

  test("shows an approval GitHub has not confirmed as pending", () => {
    viewState.data = makeView({
      approval: {
        id: "a1",
        repositoryFullName: "acme/api",
        number: 42,
        headSha: HEAD_SHA,
        checkRunId: null,
        warnings: [],
        approvedAt: "2026-11-30T09:15:00Z",
        approvedById: "u1",
        approvedByFirstName: "Ada",
        approvedByLastName: "Lovelace",
      },
    });
    const html = panel();
    expect(html).toContain(escaped(messages.approval.pending));
    expect(html).not.toContain("Approved by");
    expect(html).toContain(messages.approve);
  });
});

describe("PullRequestApprovalPanel approve", () => {
  test("offers Approve with the head it binds to when the reader may approve", () => {
    const html = panel();
    expect(html).toContain(`${messages.approve}</button>`);
    expect(html).toContain("The approval holds for head commit 0123456 only.");
    expect(html).not.toContain(escaped(messages.cannotApprove));
  });

  test.each(["PUSHER", "PULL_REQUEST_AUTHOR", "COMMIT_AUTHOR", "AGENT_OWNER", "NO_GITHUB_LOGIN"] as const)(
    "hides Approve and gives the reason %s when the reader may not approve",
    (reason) => {
      viewState.data = makeView({ canApprove: false, reason });
      const html = panel();
      expect(html).not.toContain(messages.approve);
      expect(html).toContain(escaped(messages.cannotApprove));
      expect(html).toContain(escaped(messages.reasons[reason]));
    },
  );

  test("disables Approve while the approval is on its way", () => {
    approveState.isPending = true;
    expect(panel()).toMatch(/<button[^>]*disabled=""[^>]*>.*Approve in Operate<\/button>/);
  });

  test.each([
    [
      "a 403 refusal",
      new ApiError("Forbidden", { status: 403, code: "KAZ_SEC_012", errorValues: { reason: "PUSHER" } }),
      messages.reasons.PUSHER,
    ],
    ["a 403 for an agent", new ApiError("Forbidden", { status: 403, code: "AGT_SEC_002" }), messages.errors.agentRefused],
    [
      "a 409 head moved",
      new ApiError("Conflict", { status: 409, code: "GEN_STA_001", errorValues: { currentHeadSha: OTHER_SHA } }),
      messages.errors.headMoved,
    ],
    [
      "a 409 parallel approval",
      new ApiError("Conflict", { status: 409, code: "GEN_STA_001" }),
      messages.errors.approvalInProgress,
    ],
    [
      "a 409 already approved",
      new ApiError("Conflict", { status: 409, code: "GEN_STA_004" }),
      messages.errors.alreadyApproved,
    ],
    [
      "a 422 commit without login",
      new ApiError("Unprocessable", { status: 422, code: "GEN_VAL_001", errorValues: { commitSha: HEAD_SHA } }),
      "Commit 0123456 has an author email that belongs to no GitHub account",
    ],
    [
      "a 422 repository not listed",
      new ApiError("Unprocessable", { status: 422, code: "GEN_VAL_001", errorValues: { repository: "acme/api" } }),
      messages.errors.repositoryNotListed,
    ],
    ["an unknown failure", new ApiError("The server says no", { status: 500, code: "GEN_INT_999" }), "The server says no"],
  ])("shows %s as an error next to Approve", (_name, error, text) => {
    approveState.isError = true;
    approveState.error = error;
    const html = panel();
    expect(html).toContain("border-l-destructive");
    expect(html).toContain(escaped(messages.errors.approveFailed));
    expect(html).toContain(escaped(text));
  });
});

describe("PullRequestApprovalPanel binds Approve to the head the reader saw", () => {
  // The hooks are stand-ins that do not re-render on their own, so each step
  // that changes their answer renders the panel again, as a query update would.
  const tree = () => (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <PullRequestApprovalPanel repository="acme/api" number={42} />
    </NextIntlClientProvider>
  );
  const newHead = () =>
    makeView({ headSha: OTHER_SHA, pusherLogins: ["octo-author", "octo-agent"], warnings: ["AGENTS.md"] });

  test("Approve sends the head the reader reviewed", async () => {
    const sent: unknown[] = [];
    approveState.mutate = (request) => sent.push(request);
    const screen = await renderLive(tree());

    await screen.byText(messages.approve)?.click();

    expect(sent).toEqual([{ repository: "acme/api", number: 42, headSha: HEAD_SHA }]);
  });

  test("a re-read after a failed approval does not offer Approve for the new head until the reader shows it", async () => {
    const sent: unknown[] = [];
    approveState.mutate = (request) => {
      sent.push(request);
      // GitHub did not answer, and the re-read that follows finds a new push.
      approveState = {
        ...approveState,
        isError: true,
        error: new ApiError("Bad gateway", { status: 502, code: "GHB_UPS_001" }),
      };
      viewState = { ...viewState, data: newHead() };
    };
    const screen = await renderLive(tree());

    await screen.byText(messages.approve)?.click();
    await screen.rerender(tree());

    expect(screen.byText(messages.approve)).toBeNull();
    expect(screen.text()).toContain(messages.headChanged.title);
    expect(screen.text()).toContain(
      "You looked at head commit 0123456, but the pull request's head is now fedcba9.",
    );
    expect(screen.text()).not.toContain("octo-agent");
    expect(screen.text()).toContain(messages.errors.unconfirmed);

    await screen.byText(messages.headChanged.show)?.click();
    await screen.rerender(tree());

    expect(screen.text()).not.toContain(messages.headChanged.title);
    expect(screen.text()).not.toContain(messages.errors.approveFailed);
    expect(screen.text()).toContain("octo-agent");
    expect(screen.text()).toContain("AGENTS.md");
    expect(screen.text()).toContain("The approval holds for head commit fedcba9 only.");

    await screen.byText(messages.approve)?.click();

    expect(sent).toEqual([
      { repository: "acme/api", number: 42, headSha: HEAD_SHA },
      { repository: "acme/api", number: 42, headSha: OTHER_SHA },
    ]);
  });

  test("a failed re-read and Retry do not adopt a new head either", async () => {
    const screen = await renderLive(tree());

    viewState = {
      ...viewState,
      data: undefined,
      isError: true,
      error: new ApiError("Bad gateway", { status: 502, code: "GHB_UPS_001" }),
    };
    await screen.rerender(tree());
    expect(screen.text()).toContain(messages.loadError);

    viewState = { ...viewState, data: newHead(), isError: false, error: null };
    await screen.rerender(tree());

    expect(screen.byText(messages.approve)).toBeNull();
    expect(screen.text()).toContain(messages.headChanged.title);
    expect(screen.byText(messages.headChanged.show)).not.toBeNull();
  });
});

describe("PullRequestApprovalPanel loading and load errors", () => {
  test("says it is loading until the view arrives", () => {
    viewState.data = undefined;
    const html = panel();
    expect(html).toContain(escaped(messages.loading));
    expect(html).toContain("acme/api #42");
    expect(html).not.toContain(messages.approve);
  });

  test.each([
    [new ApiError("Forbidden", { status: 403, code: "ORG_SEC_003" }), messages.errors.roleRefused],
    [
      new ApiError("Unprocessable", { status: 422, code: "GEN_VAL_001", errorValues: { commitLimit: 250 } }),
      "This pull request has more commits than GitHub lists (250)",
    ],
    [new ApiError("Bad gateway", { status: 502, code: "GHB_UPS_001" }), messages.errors.unreachable],
    [new ApiError("Not found", { status: 404, code: "KAZ_NOT_018" }), messages.errors.pullRequestNotFound],
  ])("shows a failed read with its cause and Retry", (error, text) => {
    viewState = { ...viewState, data: undefined, isError: true, error };
    const html = panel();
    expect(html).toContain("border-l-destructive");
    expect(html).toContain(escaped(messages.loadError));
    expect(html).toContain(escaped(text));
    expect(html).toContain(`${messages.retry}</button>`);
    expect(html).not.toContain(messages.approve);
  });
});

describe("PullRequestApprovalScreen", () => {
  test("asks for a pull request URL when none is named", () => {
    const html = wrap(<PullRequestApprovalScreen reference={null} />);
    expect(html).toContain(messages.empty.title);
    expect(html).toContain(escaped(messages.open.label));
    expect(html).toContain('href="/pull-requests"');
    expect(viewRequests).toEqual([]);
  });

  test("shows the named pull request with its URL in the field", () => {
    const html = wrap(<PullRequestApprovalScreen reference={{ repository: "acme/api", number: 42 }} />);
    expect(html).toContain('value="https://github.com/acme/api/pull/42"');
    expect(html).toContain("acme/api #42");
    expect(html).not.toContain(messages.empty.title);
    expect(viewRequests[0]).toEqual({ repository: "acme/api", number: 42 });
  });
});
