import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import { ChatChannelPurpose, ChatChannelType, type ChatChannelResponse } from "@/features/chat/schemas";
import { IDLE_VOICE_SESSION, type VoiceSessionSnapshot } from "../lib/voice-session";
import type { ChatVoiceParticipant } from "../schemas";

// The session, the channel list, the participants and the router are stand-ins; the stage and the messages are real.
let snapshot: VoiceSessionSnapshot = IDLE_VOICE_SESSION;
let channels: ChatChannelResponse[] | undefined;
let listed: ChatVoiceParticipant[] = [];
const replaced: string[] = [];
const noop = () => undefined;

const actualSession = { ...(await import("./voice-session-provider")) };
const actualChannels = { ...(await import("@/features/chat/hooks/use-chat-channels")) };
const actualParticipants = { ...(await import("../hooks/use-voice-participants")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
mock.module("./voice-session-provider", () => ({
  ...actualSession,
  useVoiceSession: () => ({
    ...snapshot,
    join: noop,
    leave: noop,
    toggleMic: noop,
    toggleDeafen: noop,
    toggleCamera: noop,
    toggleScreenShare: noop,
    startAudio: noop,
  }),
}));
mock.module("@/features/chat/hooks/use-chat-channels", () => ({
  ...actualChannels,
  useChatChannels: () => ({ data: channels, isSuccess: !!channels, isError: false }),
}));
mock.module("../hooks/use-voice-participants", () => ({
  ...actualParticipants,
  useVoiceChannelParticipants: () => listed,
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ replace: (href: string) => replaced.push(href) }),
}));
afterAll(() => {
  mock.module("./voice-session-provider", () => actualSession);
  mock.module("@/features/chat/hooks/use-chat-channels", () => actualChannels);
  mock.module("../hooks/use-voice-participants", () => actualParticipants);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { VoiceStage } = await import("./voice-stage");

const lounge = {
  id: "lounge",
  name: "Lounge",
  slug: "lounge",
  purpose: ChatChannelPurpose.GENERAL,
  type: ChatChannelType.VOICE,
  member: true,
} as ChatChannelResponse;

function render(patch: Partial<VoiceSessionSnapshot> = {}): string {
  snapshot = { ...IDLE_VOICE_SESSION, ...patch };
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <VoiceStage channelId="lounge" />
    </NextIntlClientProvider>
  );
}

describe("VoiceStage", () => {
  test("outside the call lists who is in it and offers to join", () => {
    channels = [lounge];
    listed = [{ userId: "ada", firstName: "Ada", lastName: "Lovelace", joinedAt: "2026-12-19T10:00:00Z" }];

    const html = render();

    expect(html).toContain("Lounge");
    expect(html).toContain("Join call");
    expect(html).toContain("Ada Lovelace");
    expect(html).not.toContain("<video");
  });

  test("an empty channel says nobody is here", () => {
    channels = [lounge];
    listed = [];

    expect(render()).toContain("Nobody is here yet");
  });

  test("in the call shows each camera, the shared screen large and who speaks", () => {
    channels = [lounge];
    listed = [];
    const track = { attach: noop, detach: noop } as never;

    const html = render({
      channel: lounge,
      state: "connected",
      activeSpeakerIds: new Set(["ada"]),
      participants: [
        { identity: "me", name: "Me Myself", local: true, camera: track, screen: null },
        { identity: "ada", name: "Ada Lovelace", local: false, camera: null, screen: track },
      ],
    });

    expect(html).not.toContain("Join call");
    expect(html).toContain("Ada Lovelace&#x27;s screen");
    expect(html.match(/<video/g)).toHaveLength(2);
    expect(html).toContain("-scale-x-100");
    expect(html).toMatch(/data-speaking="true"[^>]*>(?:(?!<\/li>).)*Ada Lovelace/);
  });

  test("never renders a text channel's stage", () => {
    channels = [{ ...lounge, type: ChatChannelType.TEXT }];

    expect(render()).toBe("");
  });
});
