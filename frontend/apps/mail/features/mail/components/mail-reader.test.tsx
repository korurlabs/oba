import { afterEach, describe, expect, spyOn, test } from "bun:test";
import type { Screen } from "@oba/shared/testing/live-render";
import { holdAnswers, requests } from "../__tests__/fake-api";
import { mailRows, press, renderMail, restore, toasts, undo } from "../__tests__/harness";
import { changeMails } from "../__tests__/mail-store";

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

  test("archiving opens the next mail, and Undo brings the mail back into the list", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "Archive");
    expect(toasts.map((toast) => toast.text)).toEqual(["Mail archived"]);
    expect(openSubject(screen)).toBe("Invitation: quarterly access review");
    expect(mailRows(screen)).toHaveLength(7);
    await undo(screen);
    expect(mailRows(screen)[0]).toContain("SLA appendix before go-live");
    // The user may be answering the next mail already, so that one stays open.
    expect(openSubject(screen)).toBe("Invitation: quarterly access review");
    expect(mailRows(screen)).toHaveLength(8);
  });

  test("deleting puts the mail in the bin and opens the next, and Undo brings it back into the list", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "Delete");
    expect(requests.map(({ line }) => line)).toContain("delete /mail/messages/atlas-sla");
    expect(toasts.map((toast) => toast.text)).toEqual(["Mail deleted"]);
    expect(openSubject(screen)).toBe("Invitation: quarterly access review");
    await undo(screen);
    expect(mailRows(screen)[0]).toContain("SLA appendix before go-live");
    expect(mailRows(screen)).toHaveLength(8);
  });

  test("a delete still on its way leaves open the mail that was picked after it", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "Atlas network check");
    await press(screen, "SLA appendix before go-live");
    const letGo = holdAnswers("delete /mail/messages/atlas-sla");
    await press(screen, "Delete");
    await press(screen, "Atlas network check");
    letGo();
    await screen.settle();
    expect(openSubject(screen)).toBe("Atlas network check");
  });

  test("an archived mail can go back to the inbox", async () => {
    const inbox = await renderMail(<MailView view="inbox" />);
    await press(inbox, "Archive");
    await inbox.unmount();
    const archive = await renderMail(<MailView view="archive" />);
    await press(archive, "Move to inbox");
    expect(archive.text()).toContain("Mail you archive appears here.");
  });

  test("the attachment is saved to Drive once", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "Save to Drive");
    expect(toasts.map((toast) => toast.text)).toEqual(["Saved in Drive"]);
    expect(screen.byText("Saved in Drive")?.disabled).toBe(true);
  });

  test("a mail that is gone says so and offers a retry and the way back", async () => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=gone");
    expect(screen.text()).toContain("This mail is no longer there");
    expect(hasButton(screen, "Try again")).toBe(true);
    await press(screen, "Back to the list");
    expect(openSubject(screen)).toBe("SLA appendix before go-live");
  });

  test("a picked mail that is gone by the time it is changed leaves the screen", async () => {
    const log = spyOn(console, "error").mockImplementation(() => undefined);
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-sla");
    changeMails([], ["atlas-sla"]);
    await press(screen, "Archive");
    expect(toasts.map((toast) => toast.text)).toEqual(["This mail is no longer there"]);
    expect(screen.text()).not.toContain("Our legal team wants it on file");
    expect(mailRows(screen)).toHaveLength(7);
    log.mockRestore();
  });

  test("an undo that comes too late says so and changes nothing", async () => {
    const log = spyOn(console, "error").mockImplementation(() => undefined);
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "Archive");
    await undo(screen);
    await undo(screen);
    expect(toasts[toasts.length - 1]?.text).toBe("It is too late to undo this.");
    expect(mailRows(screen)).toHaveLength(8);
    log.mockRestore();
  });
});
