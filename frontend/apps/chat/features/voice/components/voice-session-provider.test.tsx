import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import { VoiceSession } from "../lib/voice-session";

// The organization hook is replaced so a test can switch it; the session's
// leave is counted and still runs. The provider and the session are real.
let orgId: string | undefined;
let leaves: number;

const actualMessages = { ...(await import("@/features/chat/hooks/use-chat-messages")) };
mock.module("@/features/chat/hooks/use-chat-messages", () => ({
  ...actualMessages,
  useChatOrganizationId: () => orgId,
}));
const actualLeave = VoiceSession.prototype.leave;
VoiceSession.prototype.leave = function (this: VoiceSession) {
  leaves++;
  return actualLeave.call(this);
};
afterAll(() => {
  mock.module("@/features/chat/hooks/use-chat-messages", () => actualMessages);
  VoiceSession.prototype.leave = actualLeave;
});
beforeEach(() => {
  orgId = "org-1";
  leaves = 0;
});
afterEach(cleanup);

const { VoiceSessionProvider } = await import("./voice-session-provider");

function tree() {
  return (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <VoiceSessionProvider>
        <p>page</p>
      </VoiceSessionProvider>
    </NextIntlClientProvider>
  );
}

describe("VoiceSessionProvider", () => {
  test("keeps the call while the organization stays the same", async () => {
    const screen = await renderLive(tree());

    await screen.rerender(tree());

    expect(screen.text()).toBe("page");
    expect(leaves).toBe(0);
  });

  test("leaves the call when the user switches organization", async () => {
    const screen = await renderLive(tree());

    orgId = "org-2";
    await screen.rerender(tree());

    expect(leaves).toBe(1);
  });
});
