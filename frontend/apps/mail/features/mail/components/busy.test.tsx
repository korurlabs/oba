import { afterEach, beforeEach, describe, expect, spyOn, test, type Mock } from "bun:test";
import type { Screen } from "@oba/shared/testing/live-render";
import { CalendarView } from "@/features/calendar/components/calendar-view";
import { allowRequests, failRequests, Refusal, requests } from "../__tests__/fake-api";
import { findMail } from "../__tests__/mail-store";
import { press, renderMail, restore, toasts, undo } from "../__tests__/harness";
import { MailView } from "./mail-view";

const WAIT_S = 0.3;
const busy = (code = "STW_API_003") => new Refusal(429, code, WAIT_S);
const waitOut = async (screen: Screen) => {
  await screen.act(() => Bun.sleep(WAIT_S * 1000 + 250));
  await screen.settle();
};
const sent = (line: string) => requests.filter((request) => request.line === line);
const texts = () => toasts.map(({ text }) => text);

let log: Mock<typeof console.error>;
let warn: Mock<typeof console.warn>;
beforeEach(() => {
  log = spyOn(console, "error").mockImplementation(() => undefined);
  warn = spyOn(console, "warn").mockImplementation(() => undefined);
});
afterEach(async () => {
  log.mockRestore();
  warn.mockRestore();
  await restore();
});

describe("a mail the busy server did not take", () => {
  const SEND = "post /mail/messages";
  const TEXT = "Your mailbox is busy, so this mail was not sent yet.";
  const submit = async (screen: Screen) => {
    await screen.byTag("form")[0]?.submit();
    await screen.settle();
  };

  test.each(["STW_API_003", "STW_API_002"])(
    "keeps its text, waits for the user and goes as the same mail after %s",
    async (code) => {
      const screen = await renderMail(<MailView view="sent" />, "?compose=new");
      await screen.byAttribute("name", "to")[0]?.change("mert@korur.example");
      await screen.byTag("textarea")[0]?.change("Hello");
      failRequests(SEND, busy(code));
      await submit(screen);
      expect(texts()).toEqual([expect.stringContaining(TEXT)]);
      expect(screen.byText("Send")?.disabled).toBe(true);
      expect(screen.byTag("textarea")[0]?.value).toBe("Hello");

      allowRequests();
      await submit(screen);
      expect(sent(SEND)).toHaveLength(1);
      await waitOut(screen);
      expect(sent(SEND)).toHaveLength(1);
      expect(screen.byText("Send")?.disabled).toBe(false);

      await submit(screen);
      const ids = sent(SEND).map(({ body }) => (body as { sendId: string }).sendId);
      expect(ids).toHaveLength(2);
      expect(new Set(ids).size).toBe(1);
    }
  );

  const sendIds = (line: string) =>
    sent(line).map(({ body }) => (body as { sendId: string }).sendId);
  const written = async () => {
    const screen = await renderMail(<MailView view="sent" />, "?compose=new");
    await screen.byAttribute("name", "to")[0]?.change("mert@korur.example");
    await screen.byTag("textarea")[0]?.change("Hello");
    return screen;
  };

  test("goes once more by itself as the same mail when the server passed nothing on", async () => {
    const screen = await written();
    failRequests(SEND, busy("MAIL_API_001"));
    await submit(screen);
    expect(texts()).toEqual([]);
    expect(screen.byText("Send")?.disabled).toBe(true);
    allowRequests();
    await waitOut(screen);
    expect(sendIds(SEND)).toHaveLength(2);
    expect(new Set(sendIds(SEND)).size).toBe(1);
    expect(texts()).toEqual(["Mail sent"]);
  });

  test("says that the mailbox is busy after the second time, and keeps the text", async () => {
    const screen = await written();
    failRequests(SEND, busy("MAIL_API_001"));
    await submit(screen);
    await waitOut(screen);
    expect(sendIds(SEND)).toHaveLength(2);
    expect(new Set(sendIds(SEND)).size).toBe(1);
    expect(texts()).toEqual([expect.stringContaining(TEXT)]);
    expect(screen.byTag("textarea")[0]?.value).toBe("Hello");
  });

  test.each([
    ["a reply", "?mail=atlas-network", "post /mail/messages/atlas-network/reply", null],
    ["a draft", "?compose=new", "post /mail/drafts", "Save as draft"],
  ])(
    "is %s that goes once more when the server passed nothing on",
    async (_, query, line, button) => {
      const screen = await renderMail(<MailView view="inbox" />, query);
      await screen.byTag("textarea")[0]?.change("Thanks!");
      failRequests(line, busy("MAIL_API_001"));
      await (button ? press(screen, button) : submit(screen));
      expect(sent(line)).toHaveLength(1);
      allowRequests();
      await waitOut(screen);
      expect(sent(line)).toHaveLength(2);
      expect(sent(line)[1]?.body).toEqual(sent(line)[0]?.body);
      expect(texts()).toHaveLength(1);
      expect(texts()[0]).not.toContain("busy");
    }
  );

  test("is not called unsent when an earlier try may have sent it, and the button still rests", async () => {
    const screen = await renderMail(<MailView view="sent" />, "?compose=new");
    await screen.byAttribute("name", "to")[0]?.change("mert@korur.example");
    failRequests(SEND, new Refusal(502, "MAIL_UPS_002"));
    await submit(screen);
    failRequests(SEND, busy());
    await submit(screen);
    expect(sent(SEND)).toHaveLength(2);
    expect(texts()).toEqual([
      expect.stringContaining("We could not confirm that this mail was sent"),
    ]);
    expect(screen.byText("Send")?.disabled).toBe(true);
  });

  test("is a reply that also stays, with its button at rest", async () => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    await screen.byTag("textarea")[0]?.change("Thanks!");
    failRequests("post /mail/messages/atlas-network/reply", busy());
    await submit(screen);
    expect(texts()).toEqual([expect.stringContaining(TEXT)]);
    expect(screen.byText("Send")?.disabled).toBe(true);
    expect(screen.byTag("textarea")[0]?.value).toBe("Thanks!");
    await waitOut(screen);
    expect(screen.byText("Send")?.disabled).toBe(false);
  });
});

describe("a change the busy server did not make", () => {
  test("leaves the mail where it is, and the buttons rest until it can be tried", async () => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-sla");
    failRequests("patch /mail/messages/atlas-sla", busy());
    failRequests("post /mail/messages/atlas-sla/move", busy());
    await press(screen, "Archive");
    expect(texts()).toEqual([
      expect.stringContaining("Your mailbox is busy, so this was not done"),
    ]);
    expect(screen.byText("Archive")?.disabled).toBe(true);
    await waitOut(screen);
    expect(screen.byText("Archive")?.disabled).toBe(false);
  });

  test("offers an Undo again that was not done", async () => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-sla");
    await press(screen, "Archive");
    failRequests("post ", busy());
    failRequests("patch ", busy());
    await undo(screen);
    expect(texts().at(-1)).toContain("Your mailbox is busy");
    // The wait can be longer than a message stays by itself.
    expect(toasts.at(-1)?.duration).toBe(Infinity);
    allowRequests();
    const before = requests.length;
    await undo(screen);
    expect(requests.length).toBeGreaterThan(before);
    expect(findMail("atlas-sla")?.folder).toBe("inbox");
  });
});

describe("marking a mail read on a busy server", () => {
  const READ = "post /mail/messages/access-review/read";
  const open = async () => {
    expect(findMail("access-review")?.isUnread).toBe(true);
    return renderMail(<MailView view="inbox" />, "?mail=access-review");
  };

  test.each(["STW_API_003", "MAIL_API_001"])(
    "is asked once more after %s, and once only",
    async (code) => {
      failRequests(READ, busy(code));
      const screen = await open();
      allowRequests();
      await waitOut(screen);
      await waitOut(screen);
      expect(sent(READ)).toHaveLength(2);
      expect(findMail("access-review")?.isUnread).toBe(false);
      expect(texts()).toEqual([]);
    }
  );

  test.each(["STW_API_003", "MAIL_API_001"])(
    "is given up after a second %s, with a word",
    async (code) => {
      failRequests(READ, busy(code));
      const screen = await open();
      await waitOut(screen);
      await waitOut(screen);
      await waitOut(screen);
      expect(sent(READ)).toHaveLength(2);
      expect(texts()).toEqual([expect.stringContaining("Your mailbox is busy")]);
    }
  );
});

describe("reading from a busy server", () => {
  const LIST = "get /mail/messages";

  test("is tried once more by itself, without a word", async () => {
    failRequests(LIST, busy());
    const screen = await renderMail(<MailView view="inbox" />);
    expect(screen.text()).not.toContain("busy");
    allowRequests();
    await waitOut(screen);
    expect(sent(LIST)).toHaveLength(2);
    expect(screen.text()).toContain("Atlas");
  });

  test("says so after the second refusal, and waits for the user", async () => {
    failRequests(LIST, busy());
    const screen = await renderMail(<MailView view="inbox" />);
    await waitOut(screen);
    expect(screen.text()).toContain("Your mailbox is busy");
    await waitOut(screen);
    expect(sent(LIST)).toHaveLength(2);
    allowRequests();
    await press(screen, "Try again");
    expect(screen.text()).toContain("Atlas");
  });

  test("goes the same way for the calendar", async () => {
    failRequests("get /mail/calendar/events", busy());
    const screen = await renderMail(<CalendarView today="2026-12-24" />);
    await waitOut(screen);
    await waitOut(screen);
    expect(sent("get /mail/calendar/events")).toHaveLength(2);
    expect(screen.text()).toContain("Your mailbox is busy");
  });
});
