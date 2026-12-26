import { afterEach, beforeEach, describe, expect, mock, spyOn, test, type Mock } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import type { Handle, Screen } from "@oba/shared/testing/live-render";
import * as mailApi from "../api";
import { button, press, renderMail, restore, toasts, TwoPages } from "../__tests__/harness";
import { MailNotSentError } from "../lib/change-error";
import { findMail, findMails } from "../sample/mail-store";

/** The sample answers at once and always says "sent"; a test can hold an answer back or refuse it. */
type StandIn = (request: unknown) => Promise<unknown>;
const standIns = new Map<string, StandIn>();
const calls: string[] = [];
const actualApi = { ...mailApi };
const through =
  <Request, Answer>(name: string, actual: (request: Request) => Promise<Answer>) =>
  (request: Request): Promise<Answer> => {
    calls.push(name);
    const standIn = standIns.get(name);
    return standIn ? (standIn(request) as Promise<Answer>) : actual(request);
  };
mock.module("../api", () => ({
  ...actualApi,
  sendMail: through("sendMail", actualApi.sendMail),
  saveDraft: through("saveDraft", actualApi.saveDraft),
  replyToMail: through("replyToMail", actualApi.replyToMail),
  moveMail: through("moveMail", actualApi.moveMail),
}));

const { MailView } = await import("./mail-view");
const { useMoveMail, useReplyToMail, useSendMail } = await import("../hooks/use-mail-changes");

/** Holds the answers of one function back until the returned function lets them go. */
function holdAnswers(name: "sendMail" | "saveDraft" | "replyToMail"): () => void {
  const waiting: (() => void)[] = [];
  const actual = actualApi[name] as StandIn;
  standIns.set(name, (request) => {
    const answer = new Promise<void>((resolve) => waiting.push(resolve));
    return answer.then(() => actual(request));
  });
  return () => {
    standIns.delete(name);
    for (const letGo of waiting) letGo();
  };
}

function refuse(name: "sendMail" | "replyToMail", error: Error): void {
  standIns.set(name, () => Promise.reject(error));
}

let log: Mock<typeof console.error>;
beforeEach(() => {
  log = spyOn(console, "error").mockImplementation(() => undefined);
});
afterEach(async () => {
  log.mockRestore();
  standIns.clear();
  calls.length = 0;
  await restore();
});

const field = (screen: Screen, name: string): Handle => {
  const [handle] = screen.byAttribute("name", name);
  if (!handle) throw new Error(`The form has no field "${name}"`);
  return handle;
};
const submit = async (screen: Screen) => {
  await screen.byTag("form")[0]?.submit();
  await screen.settle();
};

describe("sending once", () => {
  test("two presses before the page can react make one mail, one reply and one move", async () => {
    function TwoPresses() {
      const send = useSendMail("new", () => undefined);
      const reply = useReplyToMail("atlas-network");
      const move = useMoveMail();
      const mail = { from: "own", to: "mert@korur.example", subject: "", text: "Hi" } as const;
      const pressOnce = () => {
        send.mutate({ ...mail, draftId: null, attachment: null });
        reply.mutate({ text: "Hi" });
        move.mutate({ mailId: "atlas-sla", folder: "archive" });
      };
      const pressTwice = () => {
        pressOnce();
        pressOnce();
      };
      return <button onClick={pressTwice}>Twice</button>;
    }
    const screen = await renderMail(<TwoPresses />);
    await press(screen, "Twice");
    expect(calls.sort()).toEqual(["moveMail", "replyToMail", "sendMail"]);
  });

  test.each([
    ["Send", "sendMail"],
    ["Save as draft", "saveDraft"],
  ] as const)("%s under way holds the form after a look at another page", async (action, name) => {
    const screen = await renderMail(<TwoPages views={["sent", "inbox"]} />, "?compose=new");
    await field(screen, "to").change("mert@korur.example");
    const letGo = holdAnswers(name);
    await (action === "Send" ? submit(screen) : press(screen, action));
    await press(screen, "Go to inbox");
    await press(screen, "Go to sent");
    expect(field(screen, "to").value).toBe("mert@korur.example");
    expect(button(screen, "Send").disabled).toBe(true);
    await submit(screen);
    letGo();
    await screen.settle();
    expect(screen.byAttribute("name", "to")).toEqual([]);
    expect(calls.filter((call) => call === name)).toHaveLength(1);
  });
});

describe("a send that fails", () => {
  const UNCLEAR = "We could not confirm that this mail was sent. Check Sent before you try again.";
  const OUTSIDE =
    "This mail was not sent. Mail to addresses outside Korur cannot be sent yet: someone@outside.example";
  const failures = [
    ["the connection broke", new ApiError("Network Error"), UNCLEAR],
    [
      "an address is outside Korur",
      new MailNotSentError("recipientOutside", ["someone@outside.example"]),
      OUTSIDE,
    ],
  ] as const;

  test.each(failures)(
    "says so when %s, offers no undo and keeps the text and the draft",
    async (_, error, text) => {
      const before = await renderMail(<MailView view="sent" />, "?compose=new");
      await field(before, "to").change("someone@outside.example");
      await field(before, "text").change("See you on 4 January.");
      await press(before, "Save as draft");
      await before.unmount();
      toasts.length = 0;
      const [draft] = findMails("drafts", "");
      const screen = await renderMail(<MailView view="drafts" />);
      refuse("sendMail", error);
      await submit(screen);
      expect(toasts.map(({ text, action }) => ({ text, action }))).toEqual([
        { text, action: undefined },
      ]);
      expect(field(screen, "text").value).toBe("See you on 4 January.");
      expect(findMail(draft?.id ?? "")).toEqual(draft);
    }
  );

  test.each(failures)("says so when %s and keeps the text of a reply", async (_, error, text) => {
    const mail = findMail("atlas-network");
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    await screen.byTag("textarea")[0]?.change("Thanks!");
    refuse("replyToMail", error);
    await submit(screen);
    expect(toasts.map(({ text, action }) => ({ text, action }))).toEqual([
      { text, action: undefined },
    ]);
    expect(screen.byTag("textarea")[0]?.value).toBe("Thanks!");
    expect(findMail("atlas-network")).toEqual(mail);
  });
});
