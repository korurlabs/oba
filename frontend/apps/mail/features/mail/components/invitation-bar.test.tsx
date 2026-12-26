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

describe("a whole-day invitation", () => {
  test("names its day as an invitation with hours does", async () => {
    const screen = await renderMail(
      <InvitationBar
        mailId="access-review"
        invitation={{
          isAllDay: true,
          startDate: "2026-12-29",
          endDate: "2026-12-29",
          isFree: null,
        }}
        onAnswered={() => {}}
      />
    );
    expect(screen.text()).toContain("Tuesday, December 29, 2026, All day");
  });

  test("names its first and last day the same way", async () => {
    const screen = await renderMail(
      <InvitationBar
        mailId="access-review"
        invitation={{
          isAllDay: true,
          startDate: "2026-12-29",
          endDate: "2026-12-30",
          isFree: null,
        }}
        onAnswered={() => {}}
      />
    );
    expect(screen.text()).toContain("Tuesday, December 29, 2026 to Wednesday, December 30, 2026");
  });
});
