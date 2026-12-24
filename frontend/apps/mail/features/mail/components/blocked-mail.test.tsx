import { afterEach, describe, expect, test } from "bun:test";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { mailRows, press, renderMail, restore, toasts, undo } from "../__tests__/harness";
import { changeMails, findMail } from "../sample/mail-store";

const { MailView } = await import("./mail-view");

afterEach(restore);

describe("a blocked mail", () => {
  test("shows why it was blocked, and neither its text nor a reply box", async () => {
    const screen = await renderMail(<MailView view="blocked" />);
    expect(screen.text()).toContain("This mail is not from Atlas Lojistik");
    expect(screen.text()).toContain("The bank account does not match the one in Relations.");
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

  test("is gone after it was deleted, also for the browser's Back button", async () => {
    const browser = makeQueryClient();
    const screen = await renderMail(<MailView view="blocked" />, "?mail=fake-atlas", browser);
    await press(screen, "Delete now");
    expect(screen.text()).toContain("This link wants your Korur password");
    await screen.unmount();
    const back = await renderMail(<MailView view="blocked" />, "?mail=fake-atlas", browser);
    expect(back.text()).toContain("This mail is no longer there");
    expect(back.text()).not.toContain("Delete now");
  });

  test("moves to the inbox when the user says it is safe", async () => {
    const screen = await renderMail(<MailView view="blocked" />);
    await press(screen, "It is safe, move to inbox");
    expect(mailRows(screen)).toHaveLength(2);
    await screen.unmount();
    const inbox = await renderMail(<MailView view="inbox" />, "?mail=fake-atlas");
    expect(inbox.text()).toContain("Please pay the December invoice to the new account.");
  });

  test("without evidence shows its sender and plain text, and no link", async () => {
    const blocked = findMail("fake-atlas");
    if (!blocked) throw new Error("The sample has no blocked mail");
    changeMails([{ ...blocked, block: null, text: "Pay at https://bad.example now" }]);
    const screen = await renderMail(<MailView view="blocked" />);
    expect(screen.text()).toContain("finance@atlaslojistlk.example");
    expect(screen.text()).toContain("Pay at https://bad.example now");
    expect(screen.byTag("a")).toEqual([]);
    expect(screen.text()).toContain("Delete now");
  });
});
