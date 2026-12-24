import { afterEach, describe, expect, test } from "bun:test";
import { cleanup, type Screen } from "@oba/shared/testing/live-render";
import { mailRows, press, renderMail, restore } from "../__tests__/harness";

const { MailView } = await import("./mail-view");

afterEach(restore);

const subjects = [
  "SLA appendix before go-live",
  "Invitation: quarterly access review",
  "VPN drops every afternoon",
  "Can you approve the release notes?",
  "Atlas network check",
  "Two contracts end in January",
  "Call with Ege Medikal",
  "Your Mac needs an update",
];
const rows = (screen: Screen) =>
  mailRows(screen).map((row) => subjects.find((subject) => row.includes(subject)) ?? row);

describe("MailView", () => {
  test("puts the mail that waits for an answer above the other mail", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    expect(
      screen
        .byTag("h2")
        .slice(0, 2)
        .map((heading) => heading.text)
    ).toEqual(["Needs an answer4", "Other mail4"]);
    expect(rows(screen)).toEqual(subjects);
  });

  test("narrows the inbox to unread mail and back", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await screen.byAttribute("role", "radio")[1]?.click();
    await screen.settle();
    expect(rows(screen)).toEqual([
      "Invitation: quarterly access review",
      "VPN drops every afternoon",
    ]);
    await screen.byAttribute("role", "radio")[0]?.click();
    await screen.settle();
    expect(rows(screen)).toHaveLength(8);
  });

  test("marks the picked mail as the open one", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "VPN drops every afternoon");
    const [open, ...others] = screen.byAttribute("aria-current", "true");
    expect(open?.text).toContain("Burak Öztürk, Marmara Tekstil");
    expect(others).toEqual([]);
  });

  test("searches with the text of the URL and says when nothing matches", async () => {
    const found = await renderMail(<MailView view="inbox" />, "?search=ege");
    expect(rows(found)).toEqual(["Two contracts end in January", "Call with Ege Medikal"]);
    await cleanup();
    const none = await renderMail(<MailView view="inbox" />, "?search=zzz");
    expect(none.text()).toContain("No mail matches your search.");
  });

  test("an empty folder says what will appear in it, and has no unread filter", async () => {
    const screen = await renderMail(<MailView view="archive" />);
    expect(screen.text()).toContain("Mail you archive appears here.");
    expect(screen.byAttribute("role", "radio")).toEqual([]);
  });

  test("names the recipient of a sent mail", async () => {
    const screen = await renderMail(<MailView view="sent" />);
    expect(screen.text()).toContain("To Selin Aksoy, Atlas Lojistik");
  });
});
