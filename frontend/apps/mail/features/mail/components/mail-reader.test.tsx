import { afterEach, describe, expect, spyOn, test } from "bun:test";
import type { Screen } from "@oba/shared/testing/live-render";
import { mailRows, press, renderMail, restore, toasts, undo } from "../__tests__/harness";

const { MailView } = await import("./mail-view");

afterEach(restore);

/** The subject of the open mail; the list's sections are the other headings of this level. */
const openSubject = (screen: Screen) => {
  const headings = screen.byTag("h2");
  return headings[headings.length - 1]?.text;
};
const hasButton = (screen: Screen, words: string) =>
  screen.byTag("button").some((handle) => handle.text === words);

describe("reading a mail", () => {
  test("opens the first mail with its summary, its records and its text", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    expect(openSubject(screen)).toBe("SLA appendix before go-live");
    expect(screen.text()).toContain("Summary by AI");
    expect(screen.text()).toContain("KAZ-212 Atlas go-live");
    expect(screen.text()).toContain("Our legal team wants it on file");
  });

  test("a picked mail is read, the one that merely stands open is not", async () => {
    const screen = await renderMail(<MailView view="info" />);
    expect(mailRows(screen)[0]).toContain("Unread");
    await press(screen, "VPN drops every afternoon");
    expect(mailRows(screen)[0]).not.toContain("Unread");
  });

  test("archiving opens the next mail, and Undo brings the mail back", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "Archive");
    expect(toasts.map((toast) => toast.text)).toEqual(["Mail archived"]);
    expect(openSubject(screen)).toBe("Invitation: quarterly access review");
    expect(mailRows(screen)).toHaveLength(7);
    await undo(screen);
    expect(openSubject(screen)).toBe("SLA appendix before go-live");
    expect(mailRows(screen)).toHaveLength(8);
  });

  test("an archived mail can go back to the inbox", async () => {
    const inbox = await renderMail(<MailView view="inbox" />);
    await press(inbox, "Archive");
    await inbox.unmount();
    const archive = await renderMail(<MailView view="archive" />);
    await press(archive, "Move to inbox");
    expect(archive.text()).toContain("Mail you archive appears here.");
  });

  test("a ticket is offered once, and only for mail a person wrote", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    expect(hasButton(screen, "Create ticket")).toBe(false);
    await press(screen, "VPN drops every afternoon");
    await press(screen, "Create ticket");
    expect(screen.text()).toContain("New ticket in Operate");
    expect(hasButton(screen, "Create ticket")).toBe(false);
    await press(screen, "Your Mac needs an update");
    expect(hasButton(screen, "Create ticket")).toBe(false);
  });

  test("the attachment is saved to Drive once", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "Save to Drive");
    expect(toasts.map((toast) => toast.text)).toEqual(["Saved in Drive"]);
    expect(screen.byText("Saved in Drive")?.disabled).toBe(true);
  });

  test("a mail that is gone says so and offers a retry and the way back", async () => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=gone");
    expect(screen.text()).toContain("This mail could not be opened");
    expect(hasButton(screen, "Try again")).toBe(true);
    await press(screen, "Back to the list");
    expect(openSubject(screen)).toBe("SLA appendix before go-live");
  });

  test("a change that fails says so and changes nothing", async () => {
    const log = spyOn(console, "error").mockImplementation(() => undefined);
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "Archive");
    await undo(screen);
    await undo(screen);
    expect(toasts[toasts.length - 1]?.text).toBe("That did not work. Try again.");
    expect(mailRows(screen)).toHaveLength(8);
    log.mockRestore();
  });
});
