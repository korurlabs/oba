import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import { IDLE_VOICE_SESSION, type VoiceSessionSnapshot } from "@/features/voice/lib/voice-session";
import { ChatChannelPurpose } from "../schemas";

// The reader, their presence and the call are stand-ins; the panel and the messages are real.
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualPresence = { ...(await import("../hooks/use-chat-presence")) };
const actualSession = { ...(await import("@/features/voice/components/voice-session-provider")) };
const noop = () => undefined;
const ada = { id: "ada", email: "ada@example.test", profile: { firstName: "Ada", lastName: "Lovelace" } };
let me: typeof ada | undefined = ada;
let online: boolean | undefined;
let snapshot: VoiceSessionSnapshot = IDLE_VOICE_SESSION;
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({ data: me && { data: me } }),
}));
mock.module("../hooks/use-chat-presence", () => ({ ...actualPresence, useChatPresence: () => () => online }));
mock.module("@/features/voice/components/voice-session-provider", () => ({
  ...actualSession,
  useVoiceSession: () => ({ ...snapshot, toggleMic: noop, toggleDeafen: noop }),
}));
afterAll(() => {
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
  mock.module("../hooks/use-chat-presence", () => actualPresence);
  mock.module("@/features/voice/components/voice-session-provider", () => actualSession);
});

const { ChatUserPanel } = await import("./chat-user-panel");

function render(patch: Partial<VoiceSessionSnapshot> = {}, presence?: boolean): string {
  snapshot = { ...IDLE_VOICE_SESSION, ...patch };
  online = presence;
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ChatUserPanel />
    </NextIntlClientProvider>,
  );
}

const lounge = { id: "lounge", name: "Lounge", slug: "lounge", purpose: ChatChannelPurpose.GENERAL };

describe("ChatUserPanel", () => {
  test("says whether the others see the reader online, once it is known", () => {
    expect(render({}, true)).toContain(">Online<");
    expect(render({}, false)).toContain(">Offline<");
    expect(render()).not.toMatch(/>(Online|Offline)</);
  });

  test("the microphone and deafen rest outside a call and say why", () => {
    const html = render();

    expect(html).toContain('aria-label="Mute" aria-disabled="true" title="Mute: only during a voice call"');
    expect(html).toContain('aria-label="Deafen" aria-disabled="true"');
  });

  test("shows the microphone and deafen of the call as pressed while they are on", () => {
    const html = render({ channel: lounge, state: "connected", micMuted: true, deafened: false });

    expect(html).toContain('aria-label="Mute" aria-pressed="true" aria-disabled="false"');
    expect(html).toContain('aria-label="Deafen" aria-pressed="false" aria-disabled="false"');
  });

  test("keeps the switches of the call when the reader could not be loaded", () => {
    me = undefined;
    const html = render({ channel: lounge, state: "connected", micMuted: false, deafened: false });
    me = ada;

    expect(html).toContain('aria-label="Mute" aria-pressed="false" aria-disabled="false"');
    expect(html).toContain('aria-label="Deafen" aria-pressed="false" aria-disabled="false"');
    expect(html).not.toContain("Ada Lovelace");
  });
});
