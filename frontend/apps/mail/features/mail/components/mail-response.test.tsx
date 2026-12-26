import { afterEach, describe, expect, spyOn, test } from "bun:test";
import type { Screen } from "@oba/shared/testing/live-render";
import { failRequests, Refusal } from "../__tests__/fake-api";
import { mailRows, press, renderMail, restore, toasts, TwoPages, undo } from "../__tests__/harness";
import { changeMails, findMail } from "../__tests__/mail-store";

const { MailView } = await import("./mail-view");

afterEach(restore);

const reply = (screen: Screen) => {
  const [box] = screen.byTag("textarea");
  if (!box) throw new Error("The open mail has no reply box");
  return box;
};
const send = async (screen: Screen) => {
  await screen.byTag("form")[0]?.submit();
  await screen.settle();
};
const version = async (screen: Screen, label: string) => {
  await screen
    .byAttribute("role", "radio")
    .find((item) => item.text === label)
    ?.click();
  await screen.settle();
};

describe("answering a mail", () => {
  test("offers the prepared reply, and a shorter and a Turkish one", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    expect(reply(screen).value).toContain("The signed SLA appendix is attached.");
    expect(screen.text()).toContain("drafted by AI");
    await version(screen, "Turkish");
    expect(reply(screen).value).toContain("Merhaba Selin");
  });

  test("a changed draft is no longer AI's, and survives a look at another mail", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await reply(screen).change("My own words");
    expect(screen.text()).not.toContain("drafted by AI");
    await press(screen, "Atlas network check");
    expect(reply(screen).value).toBe("");
    await press(screen, "SLA appendix before go-live");
    expect(reply(screen).value).toBe("My own words");
    await version(screen, "Normal");
    expect(reply(screen).value).toContain("The signed SLA appendix is attached.");
  });

  test("a sent reply appears in Sent, keeps the mail open and can be undone", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await send(screen);
    expect(toasts.map((toast) => toast.text)).toEqual(["Reply sent"]);
    expect(screen.byAttribute("aria-current", "true")[0]?.text).toContain("You replied");
    expect(screen.byTag("textarea")).toEqual([]);

    const sent = await renderMail(<MailView view="sent" />);
    expect(mailRows(sent)[0]).toContain("Re: SLA appendix before go-live");
    await sent.unmount();

    await undo(screen);
    expect(reply(screen).value).toContain("The signed SLA appendix is attached.");
    const afterUndo = await renderMail(<MailView view="sent" />);
    expect(mailRows(afterUndo)).toHaveLength(1);
  });

  test("a half written reply is still there after a look at another folder", async () => {
    const screen = await renderMail(<TwoPages views={["inbox", "sent"]} />);
    await version(screen, "Turkish");
    await press(screen, "Go to sent");
    await press(screen, "Go to inbox");
    expect(reply(screen).value).toContain("Merhaba Selin");
    await reply(screen).change("My own words");
    await press(screen, "Go to sent");
    expect(screen.byTag("textarea")).toEqual([]);
    await press(screen, "Go to inbox");
    expect(reply(screen).value).toBe("My own words");
  });

  test("an empty reply cannot be sent", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "Clear");
    expect(screen.byText("Send")?.disabled).toBe(true);
    await send(screen);
    expect(toasts).toEqual([]);
  });

  test("an invitation is accepted instead of replied to", async () => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=access-review");
    expect(screen.text()).toContain("December 24, 2026, 10:00 to 11:00");
    expect(screen.text()).toContain("Your calendar is free at this time.");
    expect(screen.byTag("textarea")).toEqual([]);
    await press(screen, "Accept");
    expect(toasts.map((toast) => toast.text)).toEqual(["Accepted. The event is in your calendar."]);
    expect(screen.text()).toContain("You accepted this invitation");
  });

  test("an invitation that was taken back says so, and the mail loads again without it", async () => {
    const log = spyOn(console, "error").mockImplementation(() => undefined);
    const screen = await renderMail(<MailView view="inbox" />, "?mail=access-review");
    const mail = findMail("access-review");
    if (!mail) throw new Error("The sample has no invitation");
    changeMails([{ ...mail, invitation: null }]);
    failRequests("post /mail/messages/access-review", new Refusal(404, "MAIL_NOT_004"));
    await press(screen, "Accept");
    expect(toasts.map((toast) => toast.text)).toEqual([
      "There is no invitation to answer any more. It was taken back, or the event was deleted.",
    ]);
    expect(screen.byText("Accept")).toBeNull();
    log.mockRestore();
  });

  test("mail a system sent and mail outside the inbox take no reply", async () => {
    const automatic = await renderMail(<MailView view="inbox" />, "?mail=mac-update");
    expect(automatic.byTag("textarea")).toEqual([]);
    const sent = await renderMail(<MailView view="sent" />);
    expect(sent.byTag("textarea")).toEqual([]);
  });
});
