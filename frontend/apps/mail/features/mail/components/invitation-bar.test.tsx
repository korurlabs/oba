import { afterEach, describe, expect, test } from "bun:test";
import { renderMail, restore } from "../__tests__/harness";
import { mailSchema } from "../schemas";

const { InvitationBar } = await import("./invitation-bar");

afterEach(restore);

const TIME = {
  isAllDay: false,
  startsAt: "2026-12-24T07:00:00Z",
  endsAt: "2026-12-24T08:00:00Z",
} as const;

const bar = (isFree: boolean | null) =>
  renderMail(
    <InvitationBar mailId="access-review" invitation={{ ...TIME, isFree }} onAnswered={() => {}} />
  );

describe("InvitationBar", () => {
  test("says whether the user is free at that time", async () => {
    expect((await bar(true)).text()).toContain("Your calendar is free at this time.");
    expect((await bar(false)).text()).toContain("You already have something at this time.");
  });

  test("says neither free nor busy when the user's calendar could not be read", async () => {
    const invitation = mailSchema.shape.invitation.parse({ ...TIME, isFree: null });
    const screen = await bar(invitation?.isFree ?? null);
    expect(screen.text()).toContain("December 24, 2026, 10:00 to 11:00");
    expect(screen.text()).not.toContain("free at this time");
    expect(screen.text()).not.toContain("already have something");
    expect(screen.byText("Accept")?.disabled).toBe(false);
  });
});
