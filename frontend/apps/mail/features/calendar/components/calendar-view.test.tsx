import { afterEach, describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { Screen } from "@oba/shared/testing/live-render";
import { press, renderMail, restore, toasts, undo } from "@/features/mail/__tests__/harness";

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
    expect(toasts.map((toast) => toast.text)).toEqual(["Invitation accepted"]);
    expect(panel(screen)).toContain("Access review");
    expect(screen.byText("Accept")).toBeNull();
    await screen.unmount();
    const inbox = await renderMail(<MailView view="inbox" />, "?mail=access-review");
    expect(inbox.text()).toContain("You accepted this invitation");
  });

  test("a declined event leaves the calendar and Undo brings it back", async () => {
    const screen = await calendar("?event=access-review");
    await press(screen, "Decline");
    expect(events(screen)).toHaveLength(6);
    await undo(screen);
    expect(events(screen)).toHaveLength(7);
  });
});
