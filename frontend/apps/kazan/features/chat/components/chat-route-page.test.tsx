import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { HOME_PATH } from "../lib/chat-route";
import type { ChatChannelResponse } from "../schemas";

const ORG_ID = "00000000-0000-4000-8000-000000000001";
const CHANNEL_ID = "00000000-0000-4000-8000-000000000201";

const redirect = mock((_target: { href: string; locale: string }) => {});
const listChatChannels = mock(async (): Promise<unknown> => ({ success: true, data: [] }));
let session: unknown;

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actual = {
  "@oba/shared/libs/auth": { ...(await import("@oba/shared/libs/auth")) },
  "@oba/shared/libs/i18n/navigation": { ...(await import("@oba/shared/libs/i18n/navigation")) },
  "@oba/shared/features/users/api/prefetch-me": {
    ...(await import("@oba/shared/features/users/api/prefetch-me")),
  },
  "@/components/layout/kazan-access-server": {
    ...(await import("@/components/layout/kazan-access-server")),
  },
  "@/features/chat/api": { ...(await import("@/features/chat/api")) },
};
const mocks: { [name in keyof typeof actual]: object } = {
  "@oba/shared/libs/auth": { auth: async () => session },
  "@oba/shared/libs/i18n/navigation": { redirect },
  "@oba/shared/features/users/api/prefetch-me": { prefetchMe: async () => undefined },
  "@/components/layout/kazan-access-server": { isKazanClosedOnServer: async () => false },
  "@/features/chat/api": { listChatChannels },
};
const names = Object.keys(actual) as (keyof typeof actual)[];
names.forEach((name) => mock.module(name, () => ({ ...actual[name], ...mocks[name] })));

afterAll(() => {
  names.forEach((name) => mock.module(name, () => actual[name]));
});

const { resolvePurposeChannel } = await import("./chat-route-page");

function answerWith(channel: Partial<ChatChannelResponse>) {
  listChatChannels.mockResolvedValue({
    success: true,
    data: [{ id: CHANNEL_ID, purpose: "DAILY_UPDATES", member: true, ...channel }],
  });
}

describe("the channel of the updates and pull requests pages", () => {
  beforeEach(() => {
    redirect.mockClear();
    session = { accessToken: "token", user: { defaultOrganizationId: ORG_ID } };
  });

  test("is the organization's channel of that purpose", async () => {
    answerWith({});

    expect(await resolvePurposeChannel("DAILY_UPDATES", "en")).toBe(CHANNEL_ID);
    expect(redirect).not.toHaveBeenCalled();
  });

  test("sends a reader who is not on the channel to the home page", async () => {
    answerWith({ member: false });

    await resolvePurposeChannel("DAILY_UPDATES", "tr");

    expect(redirect).toHaveBeenCalledWith({ href: HOME_PATH, locale: "tr" });
  });

  test("sends the reader to the home page when the organization has no such channel", async () => {
    answerWith({});

    expect(await resolvePurposeChannel("PULL_REQUESTS", "en")).toBeUndefined();
    expect(redirect).toHaveBeenCalledWith({ href: HOME_PATH, locale: "en" });
  });

  test("stays open on the server while the channels are unknown", async () => {
    session = null;

    expect(await resolvePurposeChannel("DAILY_UPDATES", "en")).toBeUndefined();
    expect(redirect).not.toHaveBeenCalled();
  });
});
