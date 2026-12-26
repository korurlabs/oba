import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import type { ChatVoiceChannelState } from "../schemas";

// The organization and Kazan access are stand-ins; the list, the cache and the messages are real.
const actualChatMessages = { ...(await import("@/features/chat/hooks/use-chat-messages")) };
const actualChatAccess = { ...(await import("@/components/layout/use-chat-access")) };
const actualSession = { ...(await import("./voice-session-provider")) };
let speakers: ReadonlySet<string> = new Set();
let muted: ReadonlySet<string> = new Set();
mock.module("./voice-session-provider", () => ({
  ...actualSession,
  useVoiceActiveSpeakers: () => speakers,
  useVoiceMutedParticipants: () => muted,
}));
mock.module("@/features/chat/hooks/use-chat-messages", () => ({
  ...actualChatMessages,
  useChatOrganizationId: () => "org-1",
}));
mock.module("@/components/layout/use-chat-access", () => ({
  ...actualChatAccess,
  useChatOpen: () => false,
}));
afterAll(() => {
  mock.module("@/features/chat/hooks/use-chat-messages", () => actualChatMessages);
  mock.module("@/components/layout/use-chat-access", () => actualChatAccess);
  mock.module("./voice-session-provider", () => actualSession);
});

const { VoiceParticipantList } = await import("./voice-participant-list");
const { VOICE_KEYS } = await import("../hooks/use-voice-participants");

const states: ChatVoiceChannelState[] = [
  {
    channelId: "lounge",
    participants: [
      { userId: "ada", firstName: "Ada", lastName: "Lovelace", joinedAt: "2026-12-19T10:00:00Z" },
      { userId: "grace", firstName: null, lastName: null, joinedAt: "2026-12-19T10:01:00Z" },
    ],
  },
];

function render(channelId: string): string {
  const queryClient = new QueryClient();
  queryClient.setQueryData(VOICE_KEYS.participants("org-1"), states);
  return renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <VoiceParticipantList channelId={channelId} channelName="Lounge" />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
}

describe("VoiceParticipantList", () => {
  test("lists who is in the channel in join order, with initials", () => {
    const html = render("lounge");

    expect(html).toContain('aria-label="People in Lounge"');
    expect(html.indexOf("Ada Lovelace")).toBeLessThan(html.indexOf("Unknown member"));
    expect(html).toContain("AL");
  });

  test("rings whoever speaks in the call", () => {
    speakers = new Set(["ada"]);
    const html = render("lounge");
    speakers = new Set();

    expect(html.match(/data-speaking/g)).toHaveLength(1);
    expect(html).toContain("shadow-chat-speaking");
  });

  test("marks whoever is muted in the call", () => {
    muted = new Set(["grace"]);
    const html = render("lounge");
    muted = new Set();

    expect(html.match(/aria-label="Muted"/g)).toHaveLength(1);
    expect(html.indexOf("Unknown member")).toBeLessThan(html.indexOf('aria-label="Muted"'));
  });

  test("shows nothing for a channel nobody is in", () => {
    expect(render("standup")).toBe("");
  });
});
