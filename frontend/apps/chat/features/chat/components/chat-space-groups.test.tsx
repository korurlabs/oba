import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import type { DndContextProps, DragEndEvent } from "@dnd-kit/core";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import nl from "@/locales/nl.json";
import tr from "@/locales/tr.json";
import { CHAT_LAYOUT_TOP, chatLayoutGroupId } from "../lib/chat-space-layout";
import type { ChatChannelResponse, ChatSpaceResponse } from "../schemas";

// Dragging needs a browser, so the test drops through the props the drag
// context gets; the layout, its announcements and the handles are real.
const actualCore = { ...(await import("@dnd-kit/core")) };
const actualChannels = { ...(await import("../hooks/use-chat-channels")) };
const actualMutations = { ...(await import("../hooks/use-chat-space-mutations")) };
const actualSpaces = { ...(await import("../hooks/use-chat-spaces")) };
const actualUnread = { ...(await import("../hooks/use-mark-read")) };
const actualVoice = { ...(await import("@/features/voice/components/voice-session-provider")) };
const actualLink = { ...(await import("@/components/layout/hover-prefetch-link")) };

let dnd: DndContextProps;
let saving: boolean;
let saves: unknown[];

mock.module("@dnd-kit/core", () => ({
  ...actualCore,
  DndContext: (props: DndContextProps) => {
    dnd = props;
    return <>{props.children}</>;
  },
}));
mock.module("../hooks/use-chat-channels", () => ({ ...actualChannels, useChatOpenChannelId: () => undefined }));
mock.module("../hooks/use-chat-space-mutations", () => ({
  ...actualMutations,
  useUpdateChatSpaceLayout: () => ({
    isPending: saving,
    variables: undefined,
    mutate: (variables: unknown) => saves.push(variables),
  }),
}));
mock.module("../hooks/use-chat-spaces", () => ({
  ...actualSpaces,
  useChatCollapsedSpaceGroups: () => ({ collapsed: new Set(), toggle: () => undefined }),
}));
mock.module("../hooks/use-mark-read", () => ({ ...actualUnread, useChatUnread: () => ({ data: undefined }) }));
mock.module("@/features/voice/components/voice-session-provider", () => ({
  ...actualVoice,
  useVoiceSession: () => ({ channel: null, join: () => undefined }),
}));
mock.module("@/components/layout/hover-prefetch-link", () => ({
  ...actualLink,
  HoverPrefetchLink: ({ children }: { children: ReactNode }) => <a>{children}</a>,
}));
afterAll(() => {
  mock.module("@dnd-kit/core", () => actualCore);
  mock.module("../hooks/use-chat-channels", () => actualChannels);
  mock.module("../hooks/use-chat-space-mutations", () => actualMutations);
  mock.module("../hooks/use-chat-spaces", () => actualSpaces);
  mock.module("../hooks/use-mark-read", () => actualUnread);
  mock.module("@/features/voice/components/voice-session-provider", () => actualVoice);
  mock.module("@/components/layout/hover-prefetch-link", () => actualLink);
});
beforeEach(() => {
  saving = false;
  saves = [];
});
afterEach(cleanup);

const { ChatSpaceGroups } = await import("./chat-space-groups");

const group = chatLayoutGroupId("g-1");
const space = {
  id: "s-1",
  name: "Korur",
  groups: [{ id: "g-1", version: 2, name: "Projects", position: 0 }],
} as ChatSpaceResponse;
const channel = { id: "c-1", version: 4, name: "general", slug: "general", type: "TEXT", purpose: "GENERAL", spaceId: "s-1", spaceGroupId: null, position: 0 } as ChatChannelResponse;

function render(messages: typeof en = en, locale = "en"): Promise<Screen> {
  return renderLive(
    <NextIntlClientProvider locale={locale} messages={messages} timeZone="UTC">
      <ChatSpaceGroups space={space} channels={[channel]} onNavigate={() => undefined} onEditGroup={() => undefined} />
    </NextIntlClientProvider>,
  );
}

/** Drops one row on another; answers what a screen reader hears. */
function drop(active: string, over: string): string | undefined {
  const event = { active: { id: active }, over: { id: over } } as DragEndEvent;
  const heard = dnd.accessibility?.announcements?.onDragEnd(event);
  dnd.onDragEnd?.(event);
  return heard;
}

describe("ChatSpaceGroups", () => {
  test("saves a drop that changes the layout and says where the channel went", async () => {
    await render();
    expect(drop("c-1", group)).toBe("general was dropped on Projects.");
    expect(saves).toEqual([
      {
        spaceId: "s-1",
        layout: { channels: [], groups: [{ spaceGroupId: "g-1", version: 2, channels: [{ channelId: "c-1", version: 4 }] }] },
      },
    ]);
  });

  test("says that nothing moved when a drop changes nothing", async () => {
    await render();
    expect(drop(group, CHAT_LAYOUT_TOP)).toBe("Projects was not moved.");
    expect(drop("c-1", CHAT_LAYOUT_TOP)).toBe("general was not moved.");
    expect(saves).toEqual([]);
  });

  test("the handles rest while a move is being saved", async () => {
    const handles = (screen: Screen) =>
      ["Move general", "Move Projects"].map((label) => screen.byAttribute("aria-label", label)[0]?.attribute("aria-disabled"));
    expect(handles(await render())).toEqual(["false", "false"]);
    await cleanup();
    saving = true;
    expect(handles(await render())).toEqual(["true", "true"]);
    expect(drop("c-1", group)).toBe("general was not moved.");
    expect(saves).toEqual([]);
  });

  for (const [locale, messages] of Object.entries({ en, nl, tr })) {
    test(`explains the keyboard in the reader's language (${locale})`, async () => {
      await render(messages, locale);
      expect(dnd.accessibility?.screenReaderInstructions?.draggable).toBe(messages.chat.spaces.layout.instructions);
    });
  }
});
