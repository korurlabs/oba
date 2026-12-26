import { afterEach, beforeEach, describe, expect, mock, spyOn, test, type Mock } from "bun:test";
import type { Screen } from "@oba/shared/testing/live-render";
import { allowRequests, failRequests, holdAnswers, Refusal, requests } from "../__tests__/fake-api";
import { changeMails, findMail } from "../__tests__/mail-store";
import {
  DraftsWithNewMail,
  leavePage,
  press,
  renderMail,
  restore,
  toasts,
  TwoPages,
  undo,
  recipients,
} from "../__tests__/harness";

/** What the browser's file dialog gives, which has no stand-in in these tests. */
let picked: File[] = [];
const actual = { ...(await import("./attached-files")) };
mock.module("./attached-files", () => ({
  ...actual,
  AttachButton: ({ onPick }: { onPick: (files: File[]) => void }) => (
    <button type="button" onClick={() => onPick(picked)}>
      Attach files
    </button>
  ),
}));
const saved: { name: string; content: Blob }[] = [];
mock.module("../lib/save-file", () => ({
  saveFile: (name: string, content: Blob) => saved.push({ name, content }),
}));
const { MailView } = await import("./mail-view");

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
  saved.length = 0;
});

const UPLOAD = "post /mail/attachments";
const file = (name: string, size = 5) => {
  const made = new File(["12345"], name, { type: "text/plain" });
  Object.defineProperty(made, "size", { value: size });
  return made;
};
const attach = async (screen: Screen, ...files: File[]) => {
  picked = files;
  await press(screen, "Attach files");
};
const submit = async (screen: Screen) => {
  await screen.byTag("form")[0]?.submit();
  await screen.settle();
};
const sentFiles = (line: string) => {
  const last = requests.filter((request) => request.line === line).at(-1)?.body;
  return (last as { attachments: { id: string }[] }).attachments.map(({ id }) => id);
};
const uploads = () => requests.filter(({ line }) => line === UPLOAD).length;
const texts = () => toasts.map((toast) => toast.text);

async function compose(view: "sent" | "drafts" = "sent") {
  const screen = await renderMail(<MailView view={view} />, "?compose=new");
  // The comma makes the address a chip, which the tab keeps over a new load of the page.
  await screen.byAttribute("name", "to")[0]?.change("mert@korur.example,");
  return screen;
}

describe("files of a new mail", () => {
  test("go with the mail, except the one that was removed", async () => {
    const screen = await compose();
    await attach(screen, file("a.txt"), file("b.txt"));
    await press(screen, "Remove a.txt");
    await submit(screen);
    expect(sentFiles("post /mail/messages")).toEqual(["upload-b.txt"]);
  });

  test("are saved with the draft, also when nothing else was written, and Undo keeps them", async () => {
    const screen = await renderMail(<MailView view="drafts" />, "?compose=new");
    await attach(screen, file("a.txt"));
    await press(screen, "Close");
    expect(texts()).toEqual(["Draft saved"]);
    expect(sentFiles("post /mail/drafts")).toEqual(["upload-a.txt"]);
    await undo(screen);
    expect(screen.byAttribute("aria-label", "Remove a.txt")).toHaveLength(1);
  });

  test("larger than 25 MB are refused before anything is sent, the others go up", async () => {
    const screen = await compose();
    await attach(screen, file("film.mov", 25 * 1024 * 1024 + 1), file("a.txt", 25 * 1024 * 1024));
    expect(texts()).toEqual(["film.mov was not attached. A file can be at most 25 MB."]);
    expect(uploads()).toBe(1);
  });

  test("over 25 MB together are refused before anything is sent, also in a second pick", async () => {
    const MB = 1024 * 1024;
    const screen = await compose();
    await attach(screen, file("a.pdf", 10 * MB), file("b.pdf", 10 * MB), file("c.pdf", 10 * MB));
    await attach(screen, file("d.pdf", 6 * MB), file("e.pdf", 5 * MB));
    expect(texts()).toEqual([
      "c.pdf was not attached. The files of one mail can be at most 25 MB together.",
      "d.pdf was not attached. The files of one mail can be at most 25 MB together.",
    ]);
    expect(uploads()).toBe(3);
    expect(screen.byText("25 MB of 25 MB")).not.toBeNull();
    await press(screen, "Remove a.pdf");
    expect(screen.byText("15 MB of 25 MB")).not.toBeNull();
    await attach(screen, file("d.pdf", 6 * MB));
    expect(uploads()).toBe(4);
    expect(screen.byText("21 MB of 25 MB")).not.toBeNull();
  });

  test("are counted up to the next tenth of a megabyte", async () => {
    const screen = await compose();
    await attach(screen, file("a.pdf", 1.25 * 1024 * 1024));
    expect(screen.byText("1.3 MB of 25 MB")).not.toBeNull();
  });

  test("that the server finds too large together say so and stay with the mail", async () => {
    const screen = await compose();
    await attach(screen, file("a.txt"));
    failRequests("post /mail/messages", new Refusal(422, "STW_VAL_001"));
    await submit(screen);
    expect(texts()).toEqual([
      "The files of this mail are over 25 MB together. Remove a file and try again.",
    ]);
    expect(screen.byAttribute("aria-label", "Remove a.txt")).toHaveLength(1);
  });

  test("of a forwarded mail count toward 25 MB together", async () => {
    const MB = 1024 * 1024;
    const forwarded = findMail("atlas-sla");
    if (!forwarded) throw new Error("the sample mail atlas-sla is missing");
    const large = forwarded.attachments.map((it) => ({ ...it, size: 20 * MB }));
    changeMails([{ ...forwarded, attachments: large }]);
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-sla&compose=forward");
    await attach(screen, file("a.pdf", 6 * MB));
    expect(texts()).toEqual([
      "a.pdf was not attached. The files of one mail can be at most 25 MB together.",
    ]);
    expect(uploads()).toBe(0);
  });

  test("that the mail server no longer holds make a send say what helps, and keep the text", async () => {
    const screen = await compose();
    await attach(screen, file("a.txt"));
    failRequests("post /mail/messages", new Refusal(422, "STW_VAL_002"));
    await submit(screen);
    expect(texts()).toEqual([
      "A file of this mail is no longer stored. Remove it and attach it again.",
    ]);
    expect(recipients(screen)).toEqual(["mert@korur.example"]);
  });

  test("stop at twenty", async () => {
    const screen = await compose();
    await attach(screen, ...Array.from({ length: 22 }, (_, index) => file(`${index}.txt`)));
    expect(texts()).toEqual(["A mail can have at most 20 files."]);
    expect(uploads()).toBe(20);
  });

  test.each([
    [new Refusal(429, "STW_API_001"), "You have uploaded 300 MB in an hour"],
    [new Refusal(413), "The mail server takes at most 25 MB."],
    [new Refusal(413, "MAIL_VAL_001"), "The mail server takes at most 25 MB."],
    [
      new Refusal(413, "GEN_API_008").withValues({ limitBytes: 26 * 1024 * 1024 }),
      "The mail server takes at most 26 MB.",
    ],
    [new Refusal(422, "MAIL_VAL_006"), "The file could not be read. Pick it again."],
    ["offline", "There is no connection"],
  ] as const)("say why they were not attached after %o", async (failure, reason) => {
    const screen = await compose();
    failRequests(UPLOAD, failure);
    await attach(screen, file("a.txt"));
    expect(texts()[0]).toContain("a.txt was not attached.");
    expect(texts()[0]).toContain(reason);
    expect(screen.byAttribute("aria-label", "Remove a.txt")).toEqual([]);
  });

  test("go once more by themselves when the server passed nothing on", async () => {
    const screen = await compose();
    failRequests(UPLOAD, new Refusal(429, "MAIL_API_001", 0.2));
    await attach(screen, file("a.txt"));
    allowRequests();
    await screen.act(() => Bun.sleep(400));
    await screen.settle();
    expect(uploads()).toBe(2);
    expect(texts()).toEqual([]);
    await submit(screen);
    expect(sentFiles("post /mail/messages")).toEqual(["upload-a.txt"]);
  });

  test("hold the mail back while they are on their way, and stop when the user leaves", async () => {
    const screen = await renderMail(<TwoPages views={["sent", "inbox"]} />, "?compose=new");
    failRequests(UPLOAD, "pending");
    await attach(screen, file("a.txt"));
    expect(screen.text()).toContain("Uploading a.txt");
    expect(screen.byText("Send")?.disabled).toBe(true);
    await press(screen, "Go to inbox");
    expect(texts()).toEqual([
      "The upload stopped because you left the mail. Attach the file again.",
    ]);
  });

  test("go up two at a time, and the others wait where the user sees them", async () => {
    const screen = await compose();
    const twenty = Array.from({ length: 20 }, (_, index) => file(`${index}.txt`));
    const letGo = holdAnswers(UPLOAD);
    await attach(screen, ...twenty);
    expect(uploads()).toBe(2);
    expect(screen.text()).toContain("Uploading 1.txt");
    expect(screen.text()).toContain("2.txt is waiting to be uploaded");
    expect(screen.text()).toContain("19.txt is waiting to be uploaded");
    await press(screen, "Remove 19.txt");
    letGo();
    await screen.settle();
    expect(uploads()).toBe(19);
    await submit(screen);
    expect(sentFiles("post /mail/messages")).toHaveLength(19);
  });

  test("are sent again after the time a busy server asked for", async () => {
    const screen = await compose();
    failRequests(UPLOAD, new Refusal(429, "MAIL_API_001", 0.2));
    await attach(screen, file("a.txt"), file("b.txt"), file("c.txt"));
    expect(uploads()).toBe(2);
    expect(screen.text()).toContain("a.txt is waiting to be uploaded");
    expect(texts()).toEqual([]);
    allowRequests();
    await screen.act(() => Bun.sleep(300));
    await screen.settle();
    await submit(screen);
    expect(sentFiles("post /mail/messages")).toEqual([
      "upload-a.txt",
      "upload-b.txt",
      "upload-c.txt",
    ]);
  });

  test("fail after three more tries, hold the mail back, and go up when the user asks", async () => {
    const screen = await compose();
    failRequests(UPLOAD, new Refusal(429, "STW_API_003", 0.1));
    await attach(screen, file("a.txt"));
    await screen.act(() => Bun.sleep(900));
    await screen.settle();
    expect(uploads()).toBe(4);
    expect(screen.text()).toContain("a.txt was not attached, your mailbox is busy.");
    expect(screen.byText("Send")?.disabled).toBe(true);
    allowRequests();
    await press(screen, "Try again to attach a.txt");
    expect(uploads()).toBe(5);
    await submit(screen);
    expect(sentFiles("post /mail/messages")).toEqual(["upload-a.txt"]);
  });

  test("left on their way are named when the user comes back, with no word of a new load", async () => {
    const screen = await renderMail(<TwoPages views={["sent", "inbox"]} />, "?compose=new");
    await screen.byAttribute("name", "to")[0]?.change("mert@korur.example");
    failRequests(UPLOAD, "pending");
    await attach(screen, file("a.txt"));
    await press(screen, "Go to inbox");
    await press(screen, "Go to sent");
    expect(screen.text()).toContain("Attach these files once more: a.txt");
    expect(screen.text()).not.toContain("The page was loaded again");
  });

  test("a try with a file replaced by another of the same name is another mail", async () => {
    const screen = await compose();
    await attach(screen, file("offer.pdf"));
    failRequests("post /mail/messages", new Refusal(502, "MAIL_UPS_002"));
    await submit(screen);
    allowRequests();
    await press(screen, "Remove offer.pdf");
    await attach(screen, file("offer.pdf"));
    await submit(screen);
    const sends = requests.filter(({ line }) => line === "post /mail/messages");
    const ids = sends.map(({ body }) => (body as { sendId: string }).sendId);
    expect(sentFiles("post /mail/messages")).toEqual(["upload-offer.pdf-2"]);
    expect(new Set(ids).size).toBe(2);
  });

  test("a try with another file is another mail", async () => {
    const screen = await compose();
    failRequests("post /mail/messages", "offline");
    await submit(screen);
    await attach(screen, file("a.txt"));
    allowRequests();
    await submit(screen);
    const ids = requests
      .filter(({ line }) => line === "post /mail/messages")
      .map(({ body }) => (body as { sendId: string }).sendId);
    expect(new Set(ids).size).toBe(2);
  });
});

describe("Close", () => {
  const closed = (screen: Screen) => screen.byAttribute("name", "to").length === 0;

  test("works while files wait, and the text and their names are there again", async () => {
    const screen = await renderMail(<DraftsWithNewMail />, "?compose=new");
    await screen.byAttribute("name", "text")[0]?.change("Hello");
    failRequests(UPLOAD, new Refusal(429, "MAIL_API_001", 30));
    await attach(screen, file("a.txt"), file("b.txt"));
    expect(screen.byText("Save as draft")?.disabled).toBe(true);
    await press(screen, "Close");
    expect(screen.byAttribute("name", "text")[0]?.value).not.toBe("Hello");
    expect(texts()[0]).toContain("Your text is kept in this tab");
    expect(requests.some(({ line }) => line === "post /mail/drafts")).toBe(false);
    await press(screen, "New mail");
    expect(screen.byAttribute("name", "text")[0]?.value).toBe("Hello");
    expect(screen.text()).toContain("Attach these files once more: a.txt, b.txt");
  });

  test("works while a busy server wants no draft yet", async () => {
    const screen = await compose();
    failRequests("post /mail/drafts", new Refusal(429, "STW_API_003", 30));
    await press(screen, "Close");
    expect(closed(screen)).toBe(false);
    await press(screen, "Close");
    expect(closed(screen)).toBe(true);
    expect(requests.filter(({ line }) => line === "post /mail/drafts")).toHaveLength(1);
  });

  test("lets a mail that is on its way go on", async () => {
    const screen = await compose();
    const letGo = holdAnswers("post /mail/messages");
    await submit(screen);
    await press(screen, "Close");
    expect(closed(screen)).toBe(true);
    letGo();
    await screen.settle();
    expect(texts()).toEqual(["Mail sent"]);
  });
});

describe("files of a reply", () => {
  test("go with it and are still there after a look at another folder", async () => {
    const screen = await renderMail(<TwoPages views={["inbox", "sent"]} />, "?mail=atlas-network");
    await screen.byTag("textarea")[0]?.change("Thanks!");
    await attach(screen, file("a.txt"), file("b.txt"));
    await press(screen, "Go to sent");
    await press(screen, "Go to inbox");
    await press(screen, "Atlas network check");
    await submit(screen);
    expect(sentFiles("post /mail/messages/atlas-network/reply")).toEqual([
      "upload-a.txt",
      "upload-b.txt",
    ]);
  });

  test("attached before a look at another folder count toward 25 MB together", async () => {
    const MB = 1024 * 1024;
    const screen = await renderMail(<TwoPages views={["inbox", "sent"]} />, "?mail=atlas-network");
    await attach(screen, file("a.pdf", 20 * MB));
    await press(screen, "Go to sent");
    await press(screen, "Go to inbox");
    await press(screen, "Atlas network check");
    await attach(screen, file("b.pdf", 6 * MB), file("c.pdf", 5 * MB));
    expect(texts()).toEqual([
      "b.pdf was not attached. The files of one mail can be at most 25 MB together.",
    ]);
    expect(uploads()).toBe(2);
  });
});

describe("a received file", () => {
  const NAME = "Download Board approval.pdf";

  test("is downloaded under its name", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, NAME);
    expect(saved.map(({ name }) => name)).toEqual(["Board approval.pdf"]);
    expect(await saved[0]?.content.text()).toBe("content of file-1");
  });

  test.each([
    [new Refusal(404, "MAIL_NOT_001"), "Board approval.pdf is no longer there."],
    [new Refusal(422, "MAIL_VAL_001"), "Board approval.pdf is too large to download here."],
    [new Refusal(413, "MAIL_VAL_001"), "Board approval.pdf is too large to download here."],
    [
      new Refusal(422, "MAIL_VAL_011"),
      "Board approval.pdf cannot be downloaded, because this mail is blocked.",
    ],
    [new Refusal(404, "MAIL_NOT_003"), "Board approval.pdf is no longer there."],
    [new Refusal(404, "STW_NOT_003"), "Board approval.pdf is no longer there."],
    [new Refusal(502), "The mail server does not answer"],
  ])("says why it could not be downloaded after %o", async (failure, text) => {
    const screen = await renderMail(<MailView view="inbox" />);
    failRequests("get /mail/messages/atlas-sla/attachments", failure);
    await press(screen, NAME);
    expect(texts()).toEqual([text]);
    expect(saved).toEqual([]);
  });
});

describe("files of a reply left on their way", () => {
  test("are named when the user comes back, with no word of a new load", async () => {
    const screen = await renderMail(<TwoPages views={["inbox", "sent"]} />, "?mail=atlas-network");
    failRequests(UPLOAD, "pending");
    await attach(screen, file("a.txt"));
    await press(screen, "Go to sent");
    await press(screen, "Go to inbox");
    await press(screen, "Atlas network check");
    expect(screen.text()).toContain("Attach these files once more: a.txt");
    expect(screen.text()).not.toContain("The page was loaded again");
  });
});

describe("files after a new load of the page", () => {
  const AGAIN = "Attach these files once more: ";

  test("have to be attached to the mail again, and the form names them", async () => {
    const before = await compose();
    await attach(before, file("a.txt"), file("b.txt"));
    await leavePage();

    const screen = await renderMail(<MailView view="sent" />, "?compose=new");
    expect(recipients(screen)).toEqual(["mert@korur.example"]);
    expect(screen.text()).toContain(`${AGAIN}a.txt, b.txt`);
    await attach(screen, file("a.txt"));
    expect(screen.text()).toContain(`${AGAIN}b.txt`);
    await leavePage();

    const again = await renderMail(<MailView view="sent" />, "?compose=new");
    expect(again.text()).toContain(`${AGAIN}a.txt, b.txt`);
    await submit(again);
    expect(sentFiles("post /mail/messages")).toEqual([]);
  });

  const busy = new Refusal(429, "MAIL_API_001", 30);

  test("are named as well when they waited or failed", async () => {
    const before = await compose();
    await attach(before, file("stored.txt"));
    failRequests(UPLOAD, new Refusal(429, "MAIL_API_001", 0.05));
    await attach(before, file("failed.txt"));
    await before.act(() => Bun.sleep(500));
    await before.settle();
    expect(before.text()).toContain("failed.txt was not attached");
    failRequests(UPLOAD, busy);
    await attach(before, file("a.txt"), file("b.txt"), file("c.txt"), file("dropped.txt"));
    await press(before, "Remove dropped.txt");
    expect(before.text()).not.toContain(AGAIN);
    await leavePage();

    const screen = await renderMail(<MailView view="sent" />, "?compose=new");
    expect(screen.text()).toContain(`${AGAIN}failed.txt, a.txt, b.txt, c.txt, stored.txt`);
    allowRequests();
    await attach(screen, file("a.txt"));
    expect(screen.text()).toContain(`${AGAIN}failed.txt, b.txt, c.txt, stored.txt`);
  });

  test("are named with a reply when they waited", async () => {
    const open = () => renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    const before = await open();
    failRequests(UPLOAD, busy);
    await attach(before, file("a.txt"), file("b.txt"));
    await press(before, "Clear");
    expect(before.text()).not.toContain(AGAIN);
    await leavePage();
    expect((await open()).text()).toContain(`${AGAIN}a.txt, b.txt`);
  });

  test("of a forwarded mail still go along", async () => {
    const forward = "?mail=atlas-sla&compose=forward";
    const before = await renderMail(<MailView view="inbox" />, forward);
    await before.byAttribute("name", "to")[0]?.change("mert@korur.example,");
    await leavePage();
    const screen = await renderMail(<MailView view="inbox" />, forward);
    expect(screen.text()).not.toContain(AGAIN);
    await submit(screen);
    expect(sentFiles("post /mail/messages")).toEqual(["file-1"]);
  });

  test("have to be attached to a reply again", async () => {
    const open = () => renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    const before = await open();
    await attach(before, file("a.txt"));
    await leavePage();
    const screen = await open();
    expect(screen.text()).toContain(`${AGAIN}a.txt`);
    await press(screen, "Clear");
    expect(screen.text()).not.toContain(AGAIN);
  });
});
