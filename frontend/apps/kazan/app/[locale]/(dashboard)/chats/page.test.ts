import { afterAll, beforeEach, describe, expect, mock, spyOn, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";

// Each redirect records its target and throws, as the real ones do.
class Redirected extends Error {
  constructor(readonly href: string) {
    super("redirected");
  }
}

const channel = (id: string, purpose: string, member = true) => ({ id, slug: id, name: id, purpose, type: "TEXT", member });
const CHANNELS = [
  channel("general", "GENERAL"),
  channel("updates", "DAILY_UPDATES"),
  channel("reviews", "PULL_REQUESTS"),
];
const CHAT = "https://chat.example.com";

let closed = false;
let loadChannels: () => Promise<unknown>;

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actual = {
  "@oba/shared/libs/auth": { ...(await import("@oba/shared/libs/auth")) },
  "@oba/shared/libs/i18n/navigation": { ...(await import("@oba/shared/libs/i18n/navigation")) },
  "@oba/shared/features/users/api/prefetch-me": { ...(await import("@oba/shared/features/users/api/prefetch-me")) },
  "@oba/shared/constants/apps": { ...(await import("@oba/shared/constants/apps")) },
  "@/components/layout/kazan-access-server": { ...(await import("@/components/layout/kazan-access-server")) },
  "@/features/chat/api": { ...(await import("@/features/chat/api")) },
  "next/navigation": { ...(await import("next/navigation")) },
  "next-intl/server": { ...(await import("next-intl/server")) },
};
const mocks: { [name in keyof typeof actual]: object } = {
  "@oba/shared/libs/auth": {
    auth: async () => ({ user: { id: "u1", defaultOrganizationId: "org-1" }, accessToken: "token" }),
  },
  "@oba/shared/libs/i18n/navigation": {
    redirect: ({ href }: { href: string }) => {
      throw new Redirected(href);
    },
  },
  "@oba/shared/features/users/api/prefetch-me": { prefetchMe: async () => undefined },
  "@oba/shared/constants/apps": { appUrl: () => CHAT },
  "@/components/layout/kazan-access-server": { isKazanClosedOnServer: async () => closed },
  "@/features/chat/api": { listChatChannels: () => loadChannels() },
  "next/navigation": {
    redirect: (href: string) => {
      throw new Redirected(href);
    },
  },
  "next-intl/server": { getTranslations: async () => (key: string) => key },
};
const names = Object.keys(actual) as (keyof typeof actual)[];
names.forEach((name) => mock.module(name, () => ({ ...actual[name], ...mocks[name] })));
const logged = spyOn(console, "error").mockImplementation(() => undefined);

afterAll(() => {
  names.forEach((name) => mock.module(name, () => actual[name]));
  logged.mockRestore();
});

const { default: ChatsPage } = await import("./page");

const open = (query: Record<string, string>) =>
  ChatsPage({ params: Promise.resolve({ locale: "en" }), searchParams: Promise.resolve(query) });

async function targetOf(query: Record<string, string>): Promise<string> {
  try {
    await open(query);
  } catch (error) {
    if (error instanceof Redirected) return error.href;
    throw error;
  }
  throw new Error("expected a redirect");
}

beforeEach(() => {
  closed = false;
  loadChannels = async () => ({ success: true, data: CHANNELS });
});

describe("a link to /chats that names a channel by ID", () => {
  test("opens the updates channel in Kazan at the message", async () => {
    expect(await targetOf({ channelId: "updates", jump: "m-1" })).toBe("/daily-updates?jump=m-1");
  });

  test("opens the pull requests channel in Kazan at the thread message", async () => {
    expect(await targetOf({ channelId: "reviews", thread: "t-1", threadMessage: "m-2" })).toBe(
      "/pull-requests?thread=t-1&threadMessage=m-2",
    );
  });

  test("sends any other channel and an unknown ID to Chat, unchanged", async () => {
    expect(await targetOf({ channelId: "general", jump: "m-1" })).toBe(`${CHAT}/chats?channelId=general&jump=m-1`);
    expect(await targetOf({ channelId: "gone", jump: "m-1" })).toBe(`${CHAT}/chats?channelId=gone&jump=m-1`);
  });

  test("sends a reader without Kazan to Chat", async () => {
    closed = true;
    expect(await targetOf({ channelId: "general" })).toBe(`${CHAT}/chats?channelId=general`);
  });

  test("offers another try when the channels cannot be loaded", async () => {
    loadChannels = async () => {
      throw new Error("unavailable");
    };
    const html = renderToStaticMarkup(await open({ channelId: "updates", jump: "m-1" }));
    expect(html).toContain("loadError");
    expect(html).toContain('href="/chats?channelId=updates&amp;jump=m-1"');
  });
});
