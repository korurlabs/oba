import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import type { Screen } from "@oba/shared/testing/live-render";
import { requests } from "../__tests__/fake-api";
import { mailRows, press, renderMail, restore, toasts, undo } from "../__tests__/harness";
import { changeMails, findMail } from "../__tests__/mail-store";
import { MailFolder } from "../schemas";

const { MailView } = await import("./mail-view");

afterEach(restore);

/** Deletes a sample mail, as another window does. */
function putInBin(mailId: string): void {
  const mail = findMail(mailId);
  if (!mail) throw new Error(`The sample has no mail ${mailId}`);
  changeMails([{ ...mail, folder: MailFolder.trash }]);
}

/** What can be done with the open mail; the labels stand in no other button of the page. */
const ACTIONS = ["Archive", "Later", "Move to inbox", "Delete", "Forward"];
const actions = (screen: Screen) =>
  screen
    .byTag("button")
    .map((handle) => handle.text)
    .filter((text) => ACTIONS.includes(text));

describe("the bin", () => {
  test("says what appears in it while it is empty", async () => {
    const screen = await renderMail(<MailView view="trash" />);
    expect(screen.byTag("h1")[0]?.text).toBe("Bin");
    expect(screen.text()).toContain("Mail you delete appears here.");
  });

  test("shows a deleted mail, which can go back and not be deleted once more", async () => {
    const inbox = await renderMail(<MailView view="inbox" />, "?mail=ege-call");
    await press(inbox, "Delete");
    await inbox.unmount();
    const screen = await renderMail(<MailView view="trash" />);
    expect(mailRows(screen)).toHaveLength(1);
    expect(screen.text()).toContain("They want to renew");
    expect(actions(screen)).toEqual(["Move to inbox", "Forward"]);
    expect(screen.byTag("textarea")).toEqual([]);

    await press(screen, "Move to inbox");
    expect(mailRows(screen)).toEqual([]);
    expect(findMail("ege-call")?.folder).toBe("inbox");
    await undo(screen);
    expect(mailRows(screen)).toHaveLength(1);
  });

  test("a sent mail can leave it too", async () => {
    const mail = findMail("ege-call")!;
    changeMails([{ ...mail, isOutgoing: true, folder: MailFolder.trash, isBlocked: false }]);
    expect(actions(await renderMail(<MailView view="trash" />))).toContain("Move to inbox");
  });
});

describe("a deleted mail that was never blocked", () => {
  test("shows its files, and takes them along when it is forwarded", async () => {
    const mail = { ...findMail("atlas-sla")!, isBlocked: false };
    changeMails([{ ...mail, folder: MailFolder.trash }]);
    const screen = await renderMail(<MailView view="trash" />);
    expect(screen.byAttribute("aria-label", "Download Board approval.pdf")).toHaveLength(1);
    await screen.unmount();
    const forward = await renderMail(<MailView view="trash" />, "?mail=atlas-sla&compose=forward");
    expect(forward.byAttribute("aria-label", "Remove Board approval.pdf")).toHaveLength(1);
  });
});

describe("a mail that was deleted in another window", () => {
  test("is not deleted again, and the page catches up", async () => {
    const log = spyOn(console, "error").mockImplementation(() => undefined);
    const screen = await renderMail(<MailView view="inbox" />, "?mail=ege-call");
    putInBin("ege-call");
    await press(screen, "Delete");
    expect(toasts.map(({ text }) => text)).toEqual(["This mail is in the bin already."]);
    expect(mailRows(screen)).toHaveLength(7);
    expect(actions(screen)).not.toContain("Delete");
    log.mockRestore();
  });

  test("stays open to be written on when it is a draft, and is saved as a new one", async () => {
    changeMails([{ ...findMail("ege-call")!, isOutgoing: true, folder: MailFolder.drafts }]);
    const client = makeQueryClient();
    const screen = await renderMail(<MailView view="drafts" />, "?mail=ege-call", client);
    putInBin("ege-call");
    await screen.act(() => void client.invalidateQueries());
    await screen.settle();
    await screen.byTag("textarea")[0]!.change("Rewritten");
    await press(screen, "Save as draft");
    const saved = requests.find(({ line }) => line === "post /mail/drafts")?.body;
    expect(saved).toMatchObject({ draftId: null, text: "Rewritten" });
  });
});

describe("a deleted mail in the bin list", () => {
  /** The senders whose picture is the red one of a dangerous sender. */
  const redPictures = (screen: Screen) =>
    screen
      .byTag("span")
      .filter((handle) => handle.attribute("className")?.includes("bg-danger-tint"))
      .map((handle) => handle.text);

  test("keeps the red picture when it was blocked, and an ordinary one does not get it", async () => {
    const blocked = findMail("fake-atlas");
    const ordinary = findMail("ege-call");
    if (!blocked || !ordinary) throw new Error("The sample mails are missing");
    changeMails([
      { ...blocked, folder: MailFolder.trash, isBlocked: true },
      { ...ordinary, folder: MailFolder.trash, isBlocked: false },
    ]);
    const screen = await renderMail(<MailView view="trash" />);
    expect(mailRows(screen)).toHaveLength(2);
    expect(redPictures(screen)).toHaveLength(1);
  });
});
