import { afterEach, describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { Screen } from "@oba/shared/testing/live-render";
import { failRequests, Refusal, requests } from "@/features/mail/__tests__/fake-api";
import { changeMails, findMail } from "@/features/mail/__tests__/mail-store";
import { press, renderMail, restore, toasts, undo } from "@/features/mail/__tests__/harness";
import { extraEvents, timedEvent, wholeDayEvent } from "../__tests__/sample-events";

const { CalendarView } = await import("./calendar-view");
const { MailView } = await import("@/features/mail/components/mail-view");

afterEach(restore);

const calendar = (searchParams = "", today = "2026-12-22") =>
  renderMail(<CalendarView today={today} />, searchParams);
const events = (screen: Screen) =>
  screen
    .byTag("button")
    .filter((handle) => handle.attribute("aria-pressed") !== null)
    .map((handle) => handle.text);
const panel = (screen: Screen) => screen.byTag("aside")[0]?.text ?? "";

describe("CalendarView", () => {
  test("shows the week of today with the first event of today open", async () => {
    const screen = await calendar();
    expect(screen.text()).toContain("Week 52");
    expect(events(screen)).toHaveLength(7);
    expect(panel(screen)).toContain("Release notes");
    expect(panel(screen)).toContain("13:00 to 15:00");
  });

  test("names the days it shows, also when the viewer's week reaches into the weekend", async () => {
    const screen = await calendar();
    expect(screen.byTag("h1")[0]?.text).toBe("December 21 – 25, 2026");
    await screen.unmount();
    const auckland = await renderMail(
      <NextIntlClientProvider locale="en" timeZone="Pacific/Auckland">
        <CalendarView today="2026-12-22" />
      </NextIntlClientProvider>
    );
    expect(auckland.byTag("h1")[0]?.text).toBe("December 21 – 26, 2026");
  });

  test("opens the event that is pressed", async () => {
    const screen = await calendar();
    await press(screen, "Atlas go-live check");
    expect(panel(screen)).toContain("Selin Aksoy");
    expect(panel(screen)).toContain("Bring the network check");
  });

  test("moves to another week and back to today", async () => {
    const screen = await calendar();
    await press(screen, "Next week");
    expect(screen.text()).toContain("Week 53");
    expect(events(screen)).toEqual([]);
    expect(panel(screen)).toBe("Nothing is planned this week.");
    await press(screen, "Today");
    expect(events(screen)).toHaveLength(7);
  });

  test("a link opens the week of any day, and a broken one the week of today", async () => {
    const linked = await calendar("?week=2026-12-24", "2027-02-01");
    expect(events(linked)).toHaveLength(7);
    await linked.unmount();
    const broken = await calendar("?week=soon");
    expect(broken.text()).toContain("Week 52");
  });

  test("accepting here answers the invitation in the mail", async () => {
    const screen = await calendar("?event=access-review");
    expect(events(screen).some((text) => text.includes("Not answered yet"))).toBe(true);
    await press(screen, "Accept");
    expect(toasts.map((toast) => toast.text)).toEqual(["Accepted. The event is in your calendar."]);
    expect(panel(screen)).toContain("Access review");
    expect(screen.byText("Accept")).toBeNull();
    await screen.unmount();
    const inbox = await renderMail(<MailView view="inbox" />, "?mail=access-review");
    expect(inbox.text()).toContain("You accepted this invitation");
  });

  test("accepting an invitation of a mail from the server sends the answer to the API", async () => {
    const mail = findMail("access-review");
    if (!mail) throw new Error("The sample has no invitation");
    changeMails([{ ...mail, id: "own.eaaaaab" }]);
    const event = timedEvent("z", "Audit", "2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z");
    extraEvents.push({ ...event, invitation: { answer: null, mailId: "own.eaaaaab" } });
    const screen = await calendar("?event=z");
    await press(screen, "Accept");
    expect(toasts.map((toast) => toast.text)).toEqual(["Accepted. The event is in your calendar."]);
    const answer = requests.find(
      ({ line }) => line === "post /mail/messages/own.eaaaaab/invitation-answer"
    );
    expect(answer?.body).toEqual({ answer: "accepted" });
  });

  test("a declined event leaves the calendar and Undo brings it back", async () => {
    const screen = await calendar("?event=access-review");
    await press(screen, "Decline");
    expect(events(screen)).toHaveLength(6);
    await undo(screen);
    expect(events(screen)).toHaveLength(7);
  });

  test("a whole day stands above the hours on its own day in every time zone", async () => {
    extraEvents.push(wholeDayEvent("closed", "Office closed", "2026-12-24", "2026-12-25"));
    for (const timeZone of ["Pacific/Auckland", "America/Los_Angeles"]) {
      const screen = await renderMail(
        <NextIntlClientProvider locale="en" timeZone={timeZone}>
          <CalendarView today="2026-12-22" />
        </NextIntlClientProvider>,
        "?event=closed"
      );
      expect(events(screen).filter((text) => text === "Office closed")).toHaveLength(2);
      expect(panel(screen)).toContain(
        "Thursday, December 24, 2026 to Friday, December 25, 2026All day"
      );
      await screen.unmount();
    }
  });

  test("an event without a title, people or notes shows what is known", async () => {
    extraEvents.push(
      timedEvent("bare", "", "2026-12-25T22:00:00+03:00", "2026-12-26T01:00:00+03:00")
    );
    const screen = await calendar("?event=bare");
    expect(events(screen).filter((text) => text.startsWith("No title"))).toHaveLength(2);
    expect(panel(screen)).toContain("Friday, December 25, 2026, 22:00 to Saturday, December 26");
    expect(panel(screen)).not.toContain("People");
    expect(panel(screen)).not.toContain("Notes");
  });

  test("shows the room and a join link that names its host and opens in a new tab", async () => {
    const event = timedEvent("room", "Audit", "2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z");
    const joinUrl = "https://meet.example.com/audit";
    extraEvents.push({ ...event, place: "chat", placeName: "Room 4, Istanbul", joinUrl });
    const screen = await calendar("?event=room");
    expect(panel(screen)).toContain("Room 4, Istanbul");
    const link = screen.byTag("a").find((handle) => handle.attribute("href") === joinUrl);
    expect(link?.text).toBe("Join online · meet.example.com");
    expect(link?.attribute("target")).toBe("_blank");
    expect(link?.attribute("rel")).toBe("noopener noreferrer");
  });

  test("a join link that is not https is not shown", async () => {
    const event = timedEvent("plain", "Audit", "2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z");
    extraEvents.push({ ...event, joinUrl: "http://meet.example.com/audit" });
    const screen = await calendar("?event=plain");
    expect(panel(screen)).toContain("Office");
    expect(panel(screen)).not.toContain("Join online");
  });

  test("an invitation whose mail is unknown says where to answer it", async () => {
    const event = timedEvent("x", "Audit", "2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z");
    extraEvents.push({ ...event, invitation: { answer: null } });
    const screen = await calendar("?event=x");
    expect(panel(screen)).toContain("Answer this invitation in the mail that brought it.");
    expect(screen.byText("Accept")).toBeNull();
  });

  test("a calendar that cannot be loaded says why and not that nothing is planned", async () => {
    failRequests("get /mail/calendar", new Refusal(404, "STW_NOT_001"));
    const screen = await calendar();
    expect(screen.text()).toContain("Your account has no mailbox yet");
    expect(screen.text()).not.toContain("Nothing is planned");
  });
});
