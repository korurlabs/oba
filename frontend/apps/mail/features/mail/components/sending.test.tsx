import { afterEach, beforeEach, describe, expect, spyOn, test, type Mock } from "bun:test";
import { useState } from "react";
import type { Handle, Screen } from "@oba/shared/testing/live-render";
import { changeMails, findMail, findMails } from "../__tests__/mail-store";
import { lateRefusals } from "../__tests__/mail-routes";
import { allowRequests, failRequests, holdAnswers, Refusal, requests } from "../__tests__/fake-api";
import {
  button,
  leavePage,
  press,
  renderMail,
  restore,
  toasts,
  TwoPages,
  undo,
  recipients,
} from "../__tests__/harness";

const { MailView } = await import("./mail-view");
const { useMoveMail, useReplyToMail, useSendMail } = await import("../hooks/use-mail-changes");

let log: Mock<typeof console.error>;
beforeEach(() => {
  log = spyOn(console, "error").mockImplementation(() => undefined);
});
afterEach(async () => {
  log.mockRestore();
  await restore();
});

const SEND = "post /mail/messages";
const REPLY = "post /mail/messages/atlas-network/reply";
const field = (screen: Screen, name: string): Handle => {
  const [handle] = screen.byAttribute("name", name);
  if (!handle) throw new Error(`The form has no field "${name}"`);
  return handle;
};
const submit = async (screen: Screen) => {
  await screen.byTag("form")[0]?.submit();
  await screen.settle();
};
const sendIds = (line: string) =>
  requests
    .filter((request) => request.line === line)
    .map(({ body }) => (body as { sendId: string }).sendId);

/** A written mail that only has to be sent. */
async function written(to = "mert@korur.example") {
  const screen = await renderMail(<MailView view="sent" />, "?compose=new");
  await field(screen, "to").change(to);
  await field(screen, "text").change("See you on 4 January.");
  return screen;
}

test("a mail that did not reach everybody says whom, and is not there to be sent again", async () => {
  const screen = await written();
  lateRefusals.push("mert@korur.example");
  await submit(screen);
  expect(toasts.map(({ text }) => text)).toEqual([
    "The mail was sent, but these addresses did not get it: mert@korur.example",
  ]);
  expect(screen.byTag("form")).toEqual([]);
});

test("a try that succeeds takes the message of the failed one away", async () => {
  const screen = await written("someone@outside.example");
  await submit(screen);
  expect(toasts).toHaveLength(1);
  await press(screen, "Remove someone@outside.example");
  await field(screen, "to").change("mert@korur.example");
  await submit(screen);
  expect(toasts.map(({ text }) => text)).toEqual(["Mail sent"]);
});

test("a new failure without its own reason takes the old reason away", async () => {
  const screen = await written("someone@outside.example");
  await submit(screen);
  await press(screen, "Remove someone@outside.example");
  await field(screen, "to").change("mert@korur.example");
  failRequests(SEND, new Refusal(502, "STW_UPS_001"));
  await submit(screen);
  expect(toasts.map(({ text }) => text)).toEqual(["The mail server does not answer"]);
});

describe("sending once", () => {
  test("two presses before the page can react make one mail, one reply and one move", async () => {
    function TwoPresses() {
      const send = useSendMail("new", () => undefined);
      const reply = useReplyToMail("atlas-network");
      const move = useMoveMail();
      const mail = {
        from: "own" as const,
        to: ["mert@korur.example"],
        cc: [],
        subject: "",
        text: "Hi",
      };
      const press = () => {
        send.mutate({ ...mail, draftId: null, attachments: [] });
        reply.mutate({ text: "Hi", attachments: [], replyAll: false });
        move.mutate({ mailId: "atlas-sla", folder: "archive" });
      };
      const pressTwice = () => {
        press();
        press();
      };
      return <button onClick={pressTwice}>Twice</button>;
    }
    const screen = await renderMail(<TwoPresses />);
    await press(screen, "Twice");
    const changes = requests.map(({ line }) => line).filter((line) => line.startsWith("post"));
    expect(changes.sort()).toEqual([SEND, REPLY, "post /mail/messages/atlas-sla/move"]);
  });

  test("another try of the same mail has the same id, also after a look at another page", async () => {
    const screen = await renderMail(<TwoPages views={["sent", "inbox"]} />, "?compose=new");
    await field(screen, "to").change("mert@korur.example");
    failRequests(SEND, "offline");
    await submit(screen);
    await press(screen, "Go to inbox");
    await press(screen, "Go to sent");
    allowRequests();
    await submit(screen);
    const [first, second, ...others] = sendIds(SEND);
    expect(first).toMatch(/^[0-9a-f-]{36}$/);
    expect(second).toBe(first);
    expect(others).toEqual([]);
  });

  test.each([
    ["Send", SEND],
    ["Save as draft", "post /mail/drafts"],
  ])("%s under way holds the form after a look at another page", async (action, line) => {
    const screen = await renderMail(<TwoPages views={["sent", "inbox"]} />, "?compose=new");
    await field(screen, "to").change("mert@korur.example");
    const letGo = holdAnswers(line);
    await (action === "Send" ? submit(screen) : press(screen, action));
    await press(screen, "Go to inbox");
    await press(screen, "Go to sent");
    expect(recipients(screen)).toEqual(["mert@korur.example"]);
    expect(button(screen, "Send").disabled).toBe(true);
    await submit(screen);
    letGo();
    await screen.settle();
    expect(screen.byAttribute("name", "to")).toEqual([]);
    expect(requests.filter((request) => request.line === line)).toHaveLength(1);
  });

  test("a mail that went out while another page was open leaves an empty form", async () => {
    function AndTheCalendar() {
      const [isAway, setIsAway] = useState(false);
      return (
        <>
          <button onClick={() => setIsAway(!isAway)}>Calendar</button>
          {!isAway && <MailView view="sent" />}
        </>
      );
    }
    const screen = await renderMail(<AndTheCalendar />, "?compose=new");
    await field(screen, "to").change("mert@korur.example");
    const letGo = holdAnswers(SEND);
    await submit(screen);
    await press(screen, "Calendar");
    letGo();
    await screen.settle();
    await press(screen, "Calendar");
    expect(recipients(screen)).toEqual([]);
    expect(sendIds(SEND)).toHaveLength(1);
  });

  test("another try after a new sign-in has the same id", async () => {
    const screen = await written();
    failRequests(SEND, "offline");
    await submit(screen);
    await leavePage();
    allowRequests();
    await submit(await renderMail(<MailView view="sent" />, "?compose=new"));
    expect(sendIds(SEND)).toHaveLength(2);
    expect(new Set(sendIds(SEND)).size).toBe(1);
  });

  test("a changed mail is another one", async () => {
    const screen = await written();
    failRequests(SEND, new Refusal(502, "STW_UPS_001"));
    await submit(screen);
    await field(screen, "text").change("See you on 5 January.");
    await submit(screen);
    expect(new Set(sendIds(SEND)).size).toBe(2);
  });

  test("a mail that was taken back is sent under a new id", async () => {
    const screen = await written();
    await submit(screen);
    await undo(screen);
    await screen.unmount();
    const drafts = await renderMail(<MailView view="drafts" />);
    await submit(drafts);
    expect(new Set(sendIds(SEND)).size).toBe(2);
  });

  test("a reply that was stopped but not put back says so, and its text comes back", async () => {
    const mail = findMail("atlas-network");
    if (!mail) throw new Error("The sample has no mail to answer");
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    await screen.byTag("textarea")[0]?.change("Thanks!");
    await submit(screen);
    // The answered mail is as it was; only the reply in Sent was moved by somebody.
    changeMails([mail]);
    failRequests("post /mail/undo", new Refusal(409, "MAIL_STA_001"));
    await undo(screen);
    expect(toasts.at(-1)?.text).toBe(
      "This mail was not sent, but we could not put it back as it was. It was moved or deleted in the meantime."
    );
    await press(screen, "Atlas network check");
    expect(screen.byTag("textarea")[0]?.value).toBe("Thanks!");
  });

  test("a reply from an address the user lost says so and keeps its text", async () => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    await screen.byTag("textarea")[0]?.change("Thanks!");
    failRequests(REPLY, new Refusal(422, "MAIL_VAL_003"));
    await submit(screen);
    expect(toasts.map((toast) => toast.text)).toEqual([
      "You can no longer send from this address, so this mail was not sent. Your text is still here.",
    ]);
    expect(screen.byTag("textarea")[0]?.value).toBe("Thanks!");
  });

  test("a reply whose outcome is unclear keeps its text, and its id for another try", async () => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    await screen.byTag("textarea")[0]?.change("Thanks!");
    failRequests(REPLY, new Refusal(502, "MAIL_UPS_002"));
    await submit(screen);
    expect(screen.byTag("textarea")[0]?.value).toBe("Thanks!");
    allowRequests();
    await submit(screen);
    expect(sendIds(REPLY)).toHaveLength(2);
    expect(new Set(sendIds(REPLY)).size).toBe(1);
  });
});

describe("a send that fails", () => {
  const UNCLEAR = "We could not confirm that this mail was sent. Check Sent before you try again.";

  test.each([
    ["the server does not know either", new Refusal(502, "MAIL_UPS_002"), UNCLEAR],
    ["the connection broke", "offline", UNCLEAR],
    ["something on the way gave up", new Refusal(504), UNCLEAR],
    ["the mail server is down", new Refusal(502, "STW_UPS_001"), "The mail server does not answer"],
    [
      "the mailbox is not the user's",
      new Refusal(422, "MAIL_VAL_003"),
      "You can no longer send from this address, so this mail was not sent. Your text is still here.",
    ],
    [
      "the mail is larger than the server takes",
      new Refusal(413, "GEN_API_008").withValues({ limitBytes: 26 * 1024 * 1024 }),
      "This mail is too large for the mail server, which takes at most 26 MB. Your text is still here.",
    ],
  ] as const)(
    "says so when %s, keeps the text and does not try by itself",
    async (_, failure, text) => {
      const screen = await written();
      failRequests(SEND, failure);
      await submit(screen);
      expect(toasts.map((toast) => toast.text)).toEqual([text]);
      expect(field(screen, "text").value).toBe("See you on 4 January.");
      expect(sendIds(SEND)).toHaveLength(1);
    }
  );

  const NOT_SENT = "The mail server did not accept this mail. It was not sent.";
  const NO_SERVER = "The mail server does not answer";
  const unclear = new Refusal(502, "MAIL_UPS_002");
  const refused = new Refusal(422, "MAIL_VAL_005");
  const noServer = new Refusal(502, "STW_UPS_001");

  test.each([
    ["refused twice is not sent", [refused, refused], [NOT_SENT, NOT_SENT]],
    ["refused by a server that is down says only that", [noServer], [NO_SERVER]],
    ["refused after an unclear try stays unclear", [unclear, noServer, refused], 3],
    ["refused after a lost connection stays unclear", ["offline", refused], 2],
    [
      "unclear after a refusal is unclear from then on",
      [refused, unclear, refused],
      [NOT_SENT, UNCLEAR, UNCLEAR],
    ],
    [
      "turned away by a busy server after an unclear try stays unclear",
      [unclear, new Refusal(429, "STW_API_003")],
      2,
    ],
  ] as const)("%s", async (_, failures, expected) => {
    const screen = await written();
    const said: (string | undefined)[] = [];
    for (const failure of failures) {
      failRequests(SEND, failure);
      await submit(screen);
      said.push(toasts.at(-1)?.text);
    }
    const texts = typeof expected === "number" ? Array(expected).fill(UNCLEAR) : [...expected];
    expect(said).toEqual(texts);
    expect(new Set(sendIds(SEND)).size).toBe(1);
    expect(field(screen, "text").value).toBe("See you on 4 January.");
  });

  test("a failed reply keeps its message when a reply to another mail is sent", async () => {
    function TwoReplies() {
      const first = useReplyToMail("atlas-network");
      const second = useReplyToMail("atlas-sla");
      return (
        <>
          <button onClick={() => first.mutate({ text: "Hi", attachments: [], replyAll: false })}>
            First
          </button>
          <button
            onClick={() => second.mutate({ text: "Hello", attachments: [], replyAll: false })}
          >
            Second
          </button>
        </>
      );
    }
    const screen = await renderMail(<TwoReplies />);
    failRequests(REPLY, unclear);
    await press(screen, "First");
    await press(screen, "Second");
    expect(toasts.map(({ text }) => text)).toEqual([UNCLEAR, "Reply sent"]);
    failRequests("post /mail/messages/atlas-sla/reply", refused);
    await press(screen, "Second");
    expect(toasts.map(({ text }) => text)).toEqual([UNCLEAR, "Reply sent", NOT_SENT]);
  });

  test("an unclear mail that is then sent is sent", async () => {
    const screen = await written();
    failRequests(SEND, unclear);
    await submit(screen);
    allowRequests();
    await submit(screen);
    expect(toasts.at(-1)).toMatchObject({ text: "Mail sent", action: { label: "Undo" } });
    expect(screen.byAttribute("name", "text")).toEqual([]);
  });

  test("an address refused by name settles an unclear mail", async () => {
    const screen = await written("ghost@korur.example");
    const said: (string | undefined)[] = [];
    for (const failure of [unclear, null, refused]) {
      allowRequests();
      if (failure) failRequests(SEND, failure);
      await submit(screen);
      said.push(toasts.at(-1)?.text);
    }
    expect(said).toEqual([
      UNCLEAR,
      expect.stringContaining("This mail was not sent to anybody."),
      NOT_SENT,
    ]);
  });

  test("a changed mail is judged by its own tries", async () => {
    const screen = await written();
    failRequests(SEND, unclear);
    await submit(screen);
    await field(screen, "text").change("See you on 5 January.");
    failRequests(SEND, refused);
    await submit(screen);
    expect(toasts.at(-1)?.text).toBe(NOT_SENT);
  });

  test.each(["unclear", "on its way"])(
    "a mail that was %s when the page was loaded again stays unclear",
    async (state) => {
      const screen = await written();
      if (state === "unclear") failRequests(SEND, unclear);
      const letGo = state === "on its way" ? holdAnswers(SEND) : () => undefined;
      await submit(screen);
      await leavePage();
      letGo();
      failRequests(SEND, refused);
      await submit(await renderMail(<MailView view="sent" />, "?compose=new"));
      expect(toasts.at(-1)?.text).toBe(UNCLEAR);
    }
  );

  test("a reply refused after an unclear try stays unclear", async () => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    await screen.byTag("textarea")[0]?.change("Thanks!");
    for (const failure of [unclear, refused]) {
      failRequests(REPLY, failure);
      await submit(screen);
      expect(toasts.at(-1)?.text).toBe(UNCLEAR);
    }
    expect(sendIds(REPLY)).toHaveLength(2);
  });

  const refusals = [
    [
      "someone@outside.example",
      "This mail was not sent. Mail to addresses outside Korur cannot be sent yet: someone@outside.example",
    ],
    [
      "ghost@korur.example",
      "This mail was not sent to anybody. These addresses cannot receive mail: ghost@korur.example",
    ],
  ] as const;

  test("a mailbox over its hourly limit is told so, offers no undo and keeps the text and the draft", async () => {
    const before = await written("limited@korur.example");
    await press(before, "Save as draft");
    await before.unmount();
    toasts.length = 0;
    const [draft] = findMails("drafts", "");
    const sentBefore = findMails("sent", "").length;
    const screen = await renderMail(<MailView view="drafts" />);
    await submit(screen);
    expect(toasts.map(({ text, action }) => ({ text, action }))).toEqual([
      {
        text: "You have sent a lot of mail in the last hour. Try again later.",
        action: undefined,
      },
    ]);
    expect(recipients(screen)).toEqual(["limited@korur.example"]);
    expect(findMail(draft?.id ?? "")).toEqual(draft);
    expect(findMails("sent", "")).toHaveLength(sentBefore);
  });

  test.each(refusals)(
    "a refusal of %s names the address, offers no undo and keeps the text and the draft",
    async (address, text) => {
      const before = await written(address);
      await press(before, "Save as draft");
      await before.unmount();
      toasts.length = 0;
      const [draft] = findMails("drafts", "");
      const screen = await renderMail(<MailView view="drafts" />);
      await submit(screen);
      expect(requests.find(({ line }) => line === SEND)?.body).toMatchObject({
        draftId: draft?.id,
        to: [address],
      });
      expect(toasts.map(({ text, action }) => ({ text, action }))).toEqual([
        { text, action: undefined },
      ]);
      expect(recipients(screen)).toEqual([address]);
      expect(findMail(draft?.id ?? "")).toEqual(draft);
    }
  );

  test.each(refusals)("a refusal of %s keeps the text of a reply", async (address, text) => {
    const mail = findMail("atlas-network");
    if (!mail) throw new Error("The sample has no mail to answer");
    changeMails([{ ...mail, contact: { ...mail.contact, address } }]);
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    await screen.byTag("textarea")[0]?.change("Thanks!");
    await submit(screen);
    expect(toasts.map((toast) => toast.text)).toEqual([text]);
    expect(screen.byTag("textarea")[0]?.value).toBe("Thanks!");
    expect(findMail("atlas-network")?.answer).toBe(mail.answer);
  });
});

describe("files", () => {
  test("cannot be saved by a user without Drive, who is told so", async () => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-sla");
    failRequests("post /mail/messages/atlas-sla/attachments", new Refusal(403, "APP_SEC_001"));
    await press(screen, "Save to Drive");
    expect(toasts.map(({ text }) => text)).toEqual([
      "You have no access to Drive. Ask your administrator for it.",
    ]);
  });

  test.each([
    // A busy API is asked once more by itself, after the time it names.
    [
      new Refusal(429, "MAIL_API_001", 0.1),
      "The file was not saved in Drive. Many files are on their way right now. Try again in a few seconds.",
    ],
    [new Refusal(500, "MAIL_INT_002"), "The file could not be saved in Drive. Try again later."],
  ])("refused for Drive with %o say why, and can be saved again", async (refusal, text) => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-sla");
    failRequests("post /mail/messages/atlas-sla/attachments", refusal);
    await press(screen, "Save to Drive");
    await screen.act(() => Bun.sleep(300));
    await screen.settle();
    expect(toasts.map(({ text }) => text)).toEqual([text]);
    expect(screen.byText("Save to Drive")?.disabled).toBe(false);
  });

  test.each([
    [
      new Refusal(422, "MAIL_VAL_001"),
      "The file was not saved in Drive. It is too large to save from here.",
    ],
    [new Refusal(404, "MAIL_NOT_003"), "The file was not saved in Drive. It is no longer there."],
    [new Refusal(404, "STW_NOT_003"), "The file was not saved in Drive. It is no longer there."],
    [
      new Refusal(422, "MAIL_VAL_011"),
      "The file was not saved in Drive, because this mail is blocked.",
    ],
  ])("refused for Drive with %o say why trying again does not help", async (refusal, text) => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-sla");
    failRequests("post /mail/messages/atlas-sla/attachments", refusal);
    await press(screen, "Save to Drive");
    expect(toasts.map(({ text }) => text)).toEqual([text]);
  });

  test("of a shared mailbox stay behind, and the form names them", async () => {
    const mail = findMail("atlas-sla");
    if (!mail) throw new Error("The sample has no mail with a file");
    changeMails([{ ...mail, mailbox: "info" }]);
    const screen = await renderMail(<MailView view="info" />, "?mail=atlas-sla&compose=forward");
    expect(screen.text()).toContain(
      "Not sent along, because they are in a shared mailbox: Board approval.pdf"
    );
    await field(screen, "to").change("mert@korur.example");
    await submit(screen);
    expect(requests.find(({ line }) => line === SEND)?.body).toMatchObject({ attachments: [] });
  });
});

describe("a draft", () => {
  test("that was deleted elsewhere is saved as a new one", async () => {
    const screen = await renderMail(<MailView view="drafts" />, "?compose=new");
    await field(screen, "text").change("First");
    await press(screen, "Save as draft");
    await field(screen, "text").change("Second");
    failRequests("post /mail/drafts", new Refusal(404, "MAIL_NOT_001"));
    // The first try fails; the draft is then saved without the one it continued.
    await press(screen, "Save as draft");
    const drafts = requests.filter(({ line }) => line === "post /mail/drafts");
    expect(drafts.map(({ body }) => (body as { draftId: string | null }).draftId)).toEqual([
      null,
      expect.any(String),
      null,
    ]);
    expect(field(screen, "text").value).toBe("Second");
  });

  test("saved after an unclear send is the same mail when it is sent from Drafts", async () => {
    const screen = await renderMail(<MailView view="drafts" />, "?compose=new");
    await field(screen, "to").change("mert@korur.example");
    await field(screen, "subject").change("Plans for January");
    failRequests(SEND, new Refusal(502, "MAIL_UPS_002"));
    await submit(screen);
    allowRequests();
    await press(screen, "Save as draft");
    await press(screen, "Plans for January");
    await submit(screen);
    const [first, second, ...others] = sendIds(SEND);
    expect(second).toBe(first);
    expect(others).toEqual([]);
  });

  test("with a file, saved after an unclear send, is the same mail when it is sent from Drafts", async () => {
    const forward = "?mail=atlas-sla&compose=forward";
    const screen = await renderMail(<MailView view="drafts" />, forward);
    await field(screen, "to").change("mert@korur.example");
    failRequests(SEND, new Refusal(502, "MAIL_UPS_002"));
    await submit(screen);
    allowRequests();
    await press(screen, "Save as draft");
    await press(screen, "Fwd: SLA appendix before go-live");
    await submit(screen);
    const files = requests
      .filter(({ line }) => line === SEND)
      .map(({ body }) => (body as { attachments: { id: string }[] }).attachments[0]?.id);
    expect(files).toEqual(["file-1", expect.stringMatching(/-part-1$/)]);
    const [first, second, ...others] = sendIds(SEND);
    expect(second).toBe(first);
    expect(others).toEqual([]);
  });

  test("with white space around its text and address, saved after an unclear send, is the same mail from Drafts", async () => {
    const screen = await renderMail(<MailView view="drafts" />, "?compose=new");
    await field(screen, "to").change(" mert@korur.example ");
    await field(screen, "subject").change("Plans for January");
    await field(screen, "text").change("\n\nSee you on 4 January.\n\n");
    failRequests(SEND, new Refusal(502, "MAIL_UPS_002"));
    await submit(screen);
    allowRequests();
    await press(screen, "Save as draft");
    await press(screen, "Plans for January");
    await submit(screen);
    const [first, second, ...others] = sendIds(SEND);
    expect(second).toBe(first);
    expect(others).toEqual([]);
  });

  test("with white space at the end of its subject, saved after an unclear send, is the same mail from Drafts", async () => {
    const screen = await renderMail(<MailView view="drafts" />, "?compose=new");
    await field(screen, "to").change("mert@korur.example");
    await field(screen, "subject").change("Fwd: ");
    failRequests(SEND, new Refusal(502, "MAIL_UPS_002"));
    await submit(screen);
    allowRequests();
    await press(screen, "Save as draft");
    await press(screen, "Fwd:");
    await submit(screen);
    const [first, second, ...others] = sendIds(SEND);
    expect(second).toBe(first);
    expect(others).toEqual([]);
  });

  test("saved after an unclear send and undone is still the same mail", async () => {
    const screen = await renderMail(<MailView view="drafts" />, "?compose=new");
    await field(screen, "to").change("mert@korur.example");
    await field(screen, "subject").change("Plans for January");
    failRequests(SEND, new Refusal(502, "MAIL_UPS_002"));
    await submit(screen);
    allowRequests();
    await press(screen, "Save as draft");
    await undo(screen);
    await submit(screen);
    const [first, second, ...others] = sendIds(SEND);
    expect(second).toBe(first);
    expect(others).toEqual([]);
  });

  test.each([
    ["the server cut its text", { isCut: true }],
    ["its text is longer than a mail can be", { text: "a".repeat(200_001) }],
  ])("of a mail of which %s says that only the first part is there", async (_, cut) => {
    const mail = findMail("atlas-sla");
    if (!mail) throw new Error("The sample has no mail to forward");
    changeMails([{ ...mail, ...cut }]);
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-sla&compose=forward");
    expect(screen.text()).toContain("only the first part of its text is here");
  });

  test("of a whole mail does not say that a part is missing", async () => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-sla&compose=forward");
    expect(screen.text()).not.toContain("only the first part of its text is here");
  });

  test("of a forwarded mail takes the files along", async () => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-sla&compose=forward");
    await field(screen, "to").change("mert@korur.example");
    await submit(screen);
    const body = requests.find(({ line }) => line === SEND)?.body;
    expect(body).toMatchObject({
      attachments: [{ id: "file-1", name: "Board approval.pdf", contentType: "application/pdf" }],
    });
  });
});
