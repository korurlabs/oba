import { afterAll, beforeEach, describe, expect, mock, spyOn, test } from "bun:test";

// `/chats` decides where a notification leads. Each redirect records its
// target and throws, as the real one does.
class Redirected extends Error {
  constructor(readonly target: { href: string; locale: string }) {
    super("redirected");
  }
}

const JUMP = "11111111-1111-4111-8111-111111111111";
const channel = (id: string, slug: string) => ({ id, slug, name: slug, purpose: "GENERAL", type: "TEXT", member: true });

let loadConversations: () => Promise<unknown>;

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualAuth = { ...(await import("@oba/shared/libs/auth")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualMe = { ...(await import("@oba/shared/features/users/api/prefetch-me")) };
const actualAccess = { ...(await import("@/components/layout/chat-access-server")) };
const actualChatApi = { ...(await import("@/features/chat/api")) };

mock.module("@oba/shared/libs/auth", () => ({
  ...actualAuth,
  auth: async () => ({ user: { id: "u1", defaultOrganizationId: "org-1" }, accessToken: "token" }),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  redirect: (target: { href: string; locale: string }) => {
    throw new Redirected(target);
  },
}));
mock.module("@oba/shared/features/users/api/prefetch-me", () => ({ ...actualMe, prefetchMe: async () => undefined }));
mock.module("@/components/layout/chat-access-server", () => ({
  ...actualAccess,
  isChatClosedOnServer: async () => false,
}));
mock.module("@/features/chat/api", () => ({
  ...actualChatApi,
  listChatChannels: async () => ({ success: true, data: [channel("c-1", "general"), channel("c-2", "plans")] }),
  listChatSpaces: async () => ({ success: true, data: [] }),
  listChatDirectConversations: () => loadConversations(),
}));
const logged = spyOn(console, "error").mockImplementation(() => undefined);

afterAll(() => {
  mock.module("@oba/shared/libs/auth", () => actualAuth);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/features/users/api/prefetch-me", () => actualMe);
  mock.module("@/components/layout/chat-access-server", () => actualAccess);
  mock.module("@/features/chat/api", () => actualChatApi);
  logged.mockRestore();
});

const { default: ChatsPage } = await import("./page");

/** Where the page sends a link that names `channelId` and a message. */
async function targetOf(channelId: string): Promise<string> {
  try {
    await ChatsPage({
      params: Promise.resolve({ locale: "en" }),
      searchParams: Promise.resolve({ channelId, jump: JUMP }),
    });
  } catch (error) {
    if (error instanceof Redirected) return error.target.href;
    throw error;
  }
  throw new Error("expected a redirect");
}

beforeEach(() => {
  logged.mockClear();
  loadConversations = async () => ({ success: true, data: [{ id: "d-1" }] });
});

describe("a link to /chats that names a conversation by id", () => {
  test("opens a direct message at the message", async () => {
    expect(await targetOf("d-1")).toBe(`/direct/d-1?jump=${JUMP}`);
  });

  test("opens a readable channel at the message", async () => {
    expect(await targetOf("c-2")).toBe(`/chats/plans?jump=${JUMP}`);
  });

  test("opens the default channel, without the message, for an unknown id", async () => {
    expect(await targetOf("gone")).toBe("/chats/general");
  });

  test("opens the default channel and logs it when the conversations do not load", async () => {
    loadConversations = async () => {
      throw new Error("down");
    };
    expect(await targetOf("d-1")).toBe("/chats/general");
    expect(logged).toHaveBeenCalledTimes(1);
  });
});
