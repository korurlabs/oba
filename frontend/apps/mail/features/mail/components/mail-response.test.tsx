import { afterEach, describe, expect, test } from "bun:test";
import type { Screen } from "@oba/shared/testing/live-render";
import { mailRows, press, renderMail, restore, toasts, TwoPages, undo } from "../__tests__/harness";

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

const FILE = "SLA appendix 2027, signed.pdf";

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

  test("the prepared attachment goes only with a reply that shows it", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    expect(screen.text()).toContain(FILE);
    await press(screen, `Remove ${FILE}`);
    await version(screen, "Shorter");
    expect(screen.byTag("form")[0]?.text).not.toContain(FILE);
    await version(screen, "Normal");
    await press(screen, "Clear");
    await reply(screen).change("My own words");
    expect(screen.byTag("form")[0]?.text).not.toContain(FILE);
    await send(screen);

    const sent = await renderMail(<MailView view="sent" />);
    expect(sent.text()).toContain("My own words");
    expect(sent.text()).not.toContain(FILE);
  });

  test("the prepared reply comes back with its attachment", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "Clear");
    expect(screen.byTag("form")[0]?.text).not.toContain(FILE);
    await version(screen, "Normal");
    expect(screen.byTag("form")[0]?.text).toContain(FILE);
    await send(screen);
    const sent = await renderMail(<MailView view="sent" />);
    expect(sent.text()).toContain(FILE);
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
    expect(toasts.map((toast) => toast.text)).toEqual(["Invitation accepted"]);
    expect(screen.text()).toContain("You accepted this invitation");
  });

  test("mail a system sent and mail outside the inbox take no reply", async () => {
    const automatic = await renderMail(<MailView view="inbox" />, "?mail=mac-update");
    expect(automatic.byTag("textarea")).toEqual([]);
    const sent = await renderMail(<MailView view="sent" />);
    expect(sent.byTag("textarea")).toEqual([]);
  });
});
