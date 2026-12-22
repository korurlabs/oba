import { afterEach, describe, expect, test } from "bun:test";
import { mailRows, press, renderMail, restore, toasts, undo } from "../__tests__/harness";

const { MailView } = await import("./mail-view");

afterEach(restore);

describe("a blocked mail", () => {
  test("shows why it was blocked, and neither its text nor a reply box", async () => {
    const screen = await renderMail(<MailView view="blocked" />);
    expect(screen.text()).toContain("This mail is not from Atlas Lojistik");
    expect(screen.text()).toContain("The bank account does not match the one in Otak.");
    expect(screen.byTag("mark").map((mark) => mark.text)).toEqual(["i", "l"]);
    expect(screen.text()).not.toContain("Please pay the December invoice to the new account.");
    expect(screen.byTag("textarea")).toEqual([]);
  });

  test("is deleted at once and can be brought back", async () => {
    const screen = await renderMail(<MailView view="blocked" />);
    await press(screen, "Delete now");
    expect(toasts.map((toast) => toast.text)).toEqual(["Mail deleted"]);
    expect(mailRows(screen)).toHaveLength(2);
    expect(screen.text()).toContain("This link wants your Korur password");
    await undo(screen);
    expect(mailRows(screen)).toHaveLength(3);
  });

  test("moves to the inbox when the user says it is safe", async () => {
    const screen = await renderMail(<MailView view="blocked" />);
    await press(screen, "It is safe, move to inbox");
    expect(mailRows(screen)).toHaveLength(2);
    await screen.unmount();
    const inbox = await renderMail(<MailView view="inbox" />, "?mail=fake-atlas");
    expect(inbox.text()).toContain("Please pay the December invoice to the new account.");
  });
});
