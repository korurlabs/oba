import { afterEach, describe, expect, test } from "bun:test";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { mailRows, press, renderMail, restore, toasts, undo } from "../__tests__/harness";
import { changeMails, findMail } from "../__tests__/mail-store";
import { MailFolder } from "../schemas";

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

  test("says that the mail server deletes it after 30 days", async () => {
    const screen = await renderMail(<MailView view="blocked" />);
    expect(screen.text()).toContain("Blocked mail is deleted after 30 days.");
  });

  test("is deleted at once and can be brought back", async () => {
    const screen = await renderMail(<MailView view="blocked" />);
    await press(screen, "Delete");
    expect(toasts.map((toast) => toast.text)).toEqual(["Mail deleted"]);
    expect(mailRows(screen)).toHaveLength(2);
    expect(screen.text()).toContain("This link wants your Korur password");
    await undo(screen);
    expect(mailRows(screen)).toHaveLength(3);
  });

  test.each([true, undefined])(
    "keeps its warning in the bin, without its files, when the server says %p",
    async (isBlocked) => {
      changeMails([
        {
          ...findMail("fake-atlas")!,
          folder: MailFolder.trash,
          isBlocked,
          block: null,
          html: '<a href="https://bad.example">Pay</a>',
          attachments: [{ id: "f", name: "bill.exe", contentType: "application/x-dos", size: 9 }],
        },
      ]);
      for (const params of ["", "?mail=fake-atlas&compose=forward"]) {
        const bin = await renderMail(<MailView view="trash" />, params);
        expect(bin.text()).toContain("Blocked before it reached your inbox");
        expect(bin.text()).toContain("Please pay the December invoice to the new account.");
        expect(bin.byTag("iframe")).toEqual([]);
        expect(bin.text()).not.toContain("bill.exe");
        for (const action of ["Forward", "Move to inbox", "It is safe, move to inbox", "Delete"]) {
          expect(bin.byText(action)).toBeNull();
        }
        await bin.unmount();
      }
    }
  );

  test("goes from the bin back to the blocked mail only", async () => {
    const screen = await renderMail(<MailView view="blocked" />, "?mail=fake-atlas");
    await press(screen, "Delete");
    await screen.unmount();
    const bin = await renderMail(<MailView view="trash" />);
    expect(bin.text()).toContain("This mail is not from Atlas Lojistik");
    await press(bin, "Move to Blocked");
    expect(findMail("fake-atlas")?.folder).toBe("blocked");
    expect(toasts.at(-1)?.text).toBe("Moved to Blocked");
    await undo(bin);
    expect(mailRows(bin)).toHaveLength(1);
  });

  test("stays blocked for the browser's Back button after it was deleted", async () => {
    const browser = makeQueryClient();
    const screen = await renderMail(<MailView view="blocked" />, "?mail=fake-atlas", browser);
    await press(screen, "Delete");
    await screen.unmount();
    const back = await renderMail(<MailView view="blocked" />, "?mail=fake-atlas", browser);
    expect(back.text()).toContain("Blocked before it reached your inbox");
    expect(back.byText("Forward")).toBeNull();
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
