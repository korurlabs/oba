import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";

const actualParams = { ...(await import("../../hooks/use-chat-params")) };
const actualRouter = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualConversation = { ...(await import("./chat-direct-conversation")) };

let jump: string | null = null;
const changes: unknown[] = [];
let shown: { jumpTo?: string | null; onJumpConsumed?: () => void };
mock.module("../../hooks/use-chat-params", () => ({
  ...actualParams,
  useChatParams: () => [{ jump }, (change: unknown) => changes.push(change)],
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualRouter,
  useRouter: () => ({ push: () => undefined }),
}));
mock.module("./chat-direct-conversation", () => ({
  ...actualConversation,
  ChatDirectConversation: (props: typeof shown) => {
    shown = props;
    return <p>conversation</p>;
  },
}));
afterAll(() => {
  mock.module("../../hooks/use-chat-params", () => actualParams);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualRouter);
  mock.module("./chat-direct-conversation", () => actualConversation);
});

const { ChatDirectRoute } = await import("./chat-direct-route");

describe("ChatDirectRoute", () => {
  // The shell's content area is a block, in which `flex-1` has no effect: the
  // page would grow to all its messages and push the composer out of view.
  test("takes the height of the content area, so the message list scrolls and the composer stays in view", () => {
    const root = renderToStaticMarkup(<ChatDirectRoute channelId="d1" />).match(/^<div class="([^"]*)"/)?.[1];

    expect(root?.split(" ")).toEqual(expect.arrayContaining(["flex", "h-full", "flex-col"]));
    expect(root?.split(" ")).not.toContain("flex-1");
  });

  test("takes a shown message out of the URL, so the same search result can be opened again", () => {
    jump = "m-1";
    renderToStaticMarkup(<ChatDirectRoute channelId="d1" />);
    expect(shown.jumpTo).toBe("m-1");
    expect(changes).toEqual([]);

    shown.onJumpConsumed?.();
    expect(changes).toEqual([{ jump: null }]);
  });
});
