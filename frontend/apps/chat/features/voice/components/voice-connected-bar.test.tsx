import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import { ChatChannelPurpose } from "@/features/chat/schemas";
import { IDLE_VOICE_SESSION, type VoiceSessionSnapshot } from "../lib/voice-session";

// The session is a stand-in; the bar and the messages are real.
const actualSession = { ...(await import("./voice-session-provider")) };
let snapshot: VoiceSessionSnapshot = IDLE_VOICE_SESSION;
const noop = () => undefined;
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
afterAll(() => {
  mock.module("./voice-session-provider", () => actualSession);
});

const { VoiceConnectedBar } = await import("./voice-connected-bar");

function render(patch: Partial<VoiceSessionSnapshot>): string {
  snapshot = { ...IDLE_VOICE_SESSION, ...patch };
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <VoiceConnectedBar />
    </NextIntlClientProvider>
  );
}

const lounge = { id: "lounge", name: "Lounge", slug: "lounge", purpose: ChatChannelPurpose.GENERAL };

describe("VoiceConnectedBar", () => {
  test("shows nothing outside a call", () => {
    expect(render({})).toBe("");
  });

  test("names the channel and offers mute, deafen and leave", () => {
    const html = render({ channel: lounge, state: "connected", micMuted: false });

    expect(html).toContain('aria-label="Call in Lounge"');
    expect(html).toContain("Voice connected");
    expect(html).toContain('aria-label="Mute" aria-pressed="false"');
    expect(html).toContain('aria-label="Deafen" aria-pressed="false"');
    expect(html).toContain('aria-label="Leave call"');
  });

  test("keeps the labels and marks the muted microphone and deafen as pressed", () => {
    const html = render({ channel: lounge, state: "connected", micMuted: true, deafened: true });

    expect(html).toContain('aria-label="Mute" aria-pressed="true"');
    expect(html).toContain('aria-label="Deafen" aria-pressed="true"');
  });

  test("tells a connecting call and offers sound the browser held back", () => {
    const html = render({ channel: lounge, state: "connecting", audioBlocked: true });

    expect(html).toContain("Connecting…");
    expect(html).toContain("Turn on sound");
  });

  test("links the channel to its stage", () => {
    const html = render({ channel: lounge, state: "connected" });

    expect(html).toContain('href="/chats/lounge"');
    expect(html).toContain('title="Open the call"');
  });

  test("offers the camera only when the call grants it, under one label that is pressed while on", () => {
    expect(render({ channel: lounge, state: "connected" })).not.toContain('aria-label="Camera"');

    const off = render({ channel: lounge, state: "connected", canPublishCamera: true });
    const on = render({ channel: lounge, state: "connected", canPublishCamera: true, cameraOn: true });

    expect(off).toContain('aria-label="Camera" aria-pressed="false"');
    expect(on).toContain('aria-label="Camera" aria-pressed="true"');
  });

  test("hides screen share where the browser cannot share a screen", () => {
    const html = render({ channel: lounge, state: "connected", canPublishScreen: true });

    expect(html).not.toContain("Share screen");
  });
});
