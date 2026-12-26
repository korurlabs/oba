import { afterEach, describe, expect, test } from "bun:test";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import type { Handle, Screen } from "@oba/shared/testing/live-render";
import {
  DraftsWithNewMail,
  leavePage,
  mailRows,
  nextUser,
  press,
  renderMail,
  restore,
  signInAs,
  tabHolds,
  toasts,
  TwoOrganizations,
  TwoPages,
  undo,
  recipients,
} from "../__tests__/harness";
import { changeMails, findMails } from "../__tests__/mail-store";

const { MailView } = await import("./mail-view");

afterEach(restore);

const field = (screen: Screen, name: string): Handle => {
  const [handle] = screen.byAttribute("name", name);
  if (!handle) throw new Error(`The form has no field "${name}"`);
  return handle;
};
const submit = async (screen: Screen) => {
  await screen.byTag("form")[0]?.submit();
  await screen.settle();
};

describe("writing a mail", () => {
  test("a mail without a full address is not sent", async () => {
    const screen = await renderMail(<MailView view="inbox" />, "?compose=new");
    await submit(screen);
    expect(screen.text()).toContain("Add who the mail is for.");
    await field(screen, "to").change("mert");
    await submit(screen);
    expect(screen.text()).toContain("mertnot valid");
    expect(screen.text()).toContain("Correct the addresses marked as not valid.");
    expect(toasts).toEqual([]);
  });

  test("a sent mail stands in Sent, and Undo turns it back into a draft", async () => {
    const screen = await renderMail(<MailView view="sent" />, "?compose=new");
    await field(screen, "to").change("selin@atlaslojistik.example");
    await field(screen, "subject").change("Go-live");
    await field(screen, "text").change("See you on 4 January.");
    await submit(screen);
    expect(toasts.map((toast) => toast.text)).toEqual(["Mail sent"]);
    expect(mailRows(screen)[0]).toContain("To Selin Aksoy, Atlas Lojistik");
    await undo(screen);
    expect(mailRows(screen)).toHaveLength(1);

    const drafts = await renderMail(<MailView view="drafts" />);
    expect(field(drafts, "text").value).toBe("See you on 4 January.");
  });

  test("a forwarded mail that is forwarded again keeps one Fwd", async () => {
    const screen = await renderMail(<TwoPages views={["inbox", "sent"]} />);
    await press(screen, "Forward");
    await field(screen, "to").change("mert@korur.example");
    await field(screen, "text").change("For your file");
    await submit(screen);
    await press(screen, "Go to sent");
    await press(screen, "Fwd: SLA appendix before go-live");
    await press(screen, "Forward");
    expect(field(screen, "subject").value).toBe("Fwd: SLA appendix before go-live");
  });

  test("a draft is saved without a recipient, continued and deleted", async () => {
    const screen = await renderMail(<MailView view="drafts" />, "?compose=new");
    await field(screen, "text").change("Half a thought");
    await press(screen, "Save as draft");
    expect(toasts.map((toast) => toast.text)).toEqual(["Draft saved"]);
    expect(mailRows(screen)).toHaveLength(1);
    expect(mailRows(screen)[0]).toContain("No recipient");

    await field(screen, "subject").change("A whole thought");
    await press(screen, "Save as draft");
    expect(mailRows(screen)).toHaveLength(1);
    expect(mailRows(screen)[0]).toContain("A whole thought");

    await press(screen, "Delete draft");
    expect(screen.text()).toContain("Mail you save as a draft appears here.");
  });

  test("a forwarded mail carries the text and the attachment", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "Forward");
    expect(field(screen, "subject").value).toBe("Fwd: SLA appendix before go-live");
    expect(field(screen, "text").value).toContain("Forwarded mail from Selin Aksoy");
    const [form] = screen.byTag("form");
    expect(form?.text).toContain(".pdf");
    await press(screen, "Close");
    expect(screen.text()).toContain("Our legal team wants it on file");
  });

  test("a forwarded sent mail names who received it, not who wrote it", async () => {
    const screen = await renderMail(<MailView view="sent" />);
    await press(screen, "Forward");
    expect(field(screen, "text").value).toContain("Forwarded mail to Selin Aksoy, Atlas Lojistik:");
    expect(field(screen, "text").value).not.toContain("Forwarded mail from");
  });

  test("Close saves what was written, and Undo opens it again", async () => {
    const screen = await renderMail(<MailView view="drafts" />, "?compose=new");
    await field(screen, "text").change("Half a thought");
    await press(screen, "Close");
    expect(toasts.map((toast) => toast.text)).toEqual(["Draft saved"]);
    expect(mailRows(screen)).toHaveLength(1);

    await undo(screen);
    expect(mailRows(screen)).toEqual([]);
    expect(field(screen, "text").value).toBe("Half a thought");
  });

  test.each(["Save as draft", "Close"])(
    "%s keeps the text of a draft that was replaced elsewhere as a new draft",
    async (action) => {
      const client = makeQueryClient();
      const screen = await renderMail(<MailView view="drafts" />, "?compose=new", client);
      await field(screen, "text").change("Half a thought");
      await press(screen, "Save as draft");
      const [draft] = findMails("drafts", "");
      if (!draft) throw new Error("The draft was not saved");
      await press(screen, "No recipient");
      changeMails([], [draft.id]);
      await screen.act(() => void client.invalidateQueries());
      await screen.settle();

      await field(screen, "text").change("A whole thought");
      await press(screen, action);
      expect(toasts.map((toast) => toast.text)).toEqual(["Draft saved"]);
      expect(findMails("drafts", "").map(({ text }) => text)).toEqual(["A whole thought"]);
    }
  );

  test("closing a changed draft keeps the change, and Undo keeps both", async () => {
    const screen = await renderMail(<MailView view="drafts" />, "?compose=new");
    await field(screen, "text").change("First");
    await press(screen, "Close");
    await field(screen, "text").change("Second");
    await press(screen, "Close");
    expect(mailRows(screen)[0]).toContain("Second");
    await undo(screen);
    expect(mailRows(screen)[0]).toContain("First");
    expect(field(screen, "text").value).toBe("Second");
  });

  test("Undo fills a new mail that was opened in the meantime", async () => {
    const screen = await renderMail(<DraftsWithNewMail />, "?compose=new");
    await field(screen, "text").change("Mail A");
    await press(screen, "Close");
    await press(screen, "New mail");
    expect(field(screen, "text").value).toBe("");
    await undo(screen);
    expect(field(screen, "text").value).toBe("Mail A");
    await press(screen, "Close");
    expect(mailRows(screen)[0]).toContain("Mail A");
  });

  test("writing another mail takes the Undo away, and both mails are kept", async () => {
    const screen = await renderMail(<DraftsWithNewMail />, "?compose=new");
    await field(screen, "text").change("Mail A");
    await press(screen, "Close");
    await press(screen, "New mail");
    await field(screen, "text").change("Mail B");
    expect(toasts).toEqual([]);
    await press(screen, "Close");
    expect(mailRows(screen)).toHaveLength(2);
  });

  test("writing on in a closed mail takes the Undo away, so it cannot remove the addition", async () => {
    const screen = await renderMail(<MailView view="drafts" />, "?compose=new");
    await field(screen, "text").change("First");
    await press(screen, "Close");
    await field(screen, "text").change("First and more");
    expect(toasts).toEqual([]);
    await press(screen, "Close");
    expect(mailRows(screen)).toHaveLength(1);
    expect(mailRows(screen)[0]).toContain("First and more");
  });

  test("a draft closed twice offers only the newest Undo", async () => {
    const screen = await renderMail(<MailView view="drafts" />, "?compose=new");
    await field(screen, "text").change("First");
    await press(screen, "Close");
    await field(screen, "text").change("Second");
    await press(screen, "Close");
    await field(screen, "text").change("Third");
    await press(screen, "Close");
    expect(toasts).toHaveLength(1);
    await undo(screen);
    expect(mailRows(screen)[0]).toContain("Second");
    expect(field(screen, "text").value).toBe("Third");
  });

  test.each(["Send", "Delete draft"])(
    "%s takes the Undo of the saved draft away",
    async (action) => {
      const screen = await renderMail(<MailView view="drafts" />, "?compose=new");
      await field(screen, "to").change("mert@korur.example");
      await press(screen, "Close");
      await (action === "Send" ? submit(screen) : press(screen, action));
      expect(toasts.map((toast) => toast.text)).not.toContain("Draft saved");
      expect(mailRows(screen)).toEqual([]);
    }
  );

  test("Close saves nothing when nothing was written", async () => {
    const screen = await renderMail(<MailView view="drafts" />, "?compose=new");
    await press(screen, "Close");
    expect(toasts).toEqual([]);
    expect(screen.text()).toContain("Mail you save as a draft appears here.");
  });

  test("written text is still there after a look at another folder", async () => {
    const screen = await renderMail(<TwoPages views={["inbox", "sent"]} />, "?compose=new");
    await field(screen, "to").change("mert@korur.example");
    await press(screen, "Go to sent");
    await press(screen, "Go to inbox");
    expect(recipients(screen)).toEqual(["mert@korur.example"]);
  });

  test("written text stays with the organization it was written under", async () => {
    const screen = await renderMail(
      <TwoOrganizations>
        <MailView view="inbox" />
      </TwoOrganizations>,
      "?compose=new"
    );
    await field(screen, "to").change("mert@korur.example");
    await press(screen, "Switch to org-2");
    expect(recipients(screen)).toEqual([]);
    await press(screen, "Switch to org-1");
    expect(recipients(screen)).toEqual(["mert@korur.example"]);
  });

  test("a sent text does not wait in the form to be sent again", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "Forward");
    await field(screen, "to").change("mert@korur.example");
    await submit(screen);
    await press(screen, "Forward");
    expect(recipients(screen)).toEqual([]);
  });

  test("a blocked mail cannot be forwarded by its link", async () => {
    const screen = await renderMail(
      <MailView view="blocked" />,
      "?mail=fake-atlas&compose=forward"
    );
    expect(screen.text()).toContain("This mail is not from Atlas Lojistik");
    expect(screen.byTag("form")).toEqual([]);
  });

  test("written text survives a look at another mail", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "Forward");
    await field(screen, "to").change("mert@korur.example");
    await press(screen, "Your Mac needs an update");
    expect(screen.byAttribute("name", "to")).toEqual([]);
    await press(screen, "SLA appendix before go-live");
    await press(screen, "Forward");
    expect(recipients(screen)).toEqual(["mert@korur.example"]);
  });
});

test("Undo brings a sent reply's text back, and a sent one leaves none behind", async () => {
  const screen = await renderMail(<MailView view="inbox" />);
  const reply = async () => {
    await press(screen, "VPN drops every afternoon");
    return screen.byTag("textarea")[0];
  };
  await (await reply())?.change("Thank you");
  await submit(screen);
  await undo(screen);
  expect((await reply())?.value).toBe("Thank you");
  await submit(screen);
  await leavePage();
  expect(tabHolds("Thank you")).toBe(false);
});

describe("a new load of the page", () => {
  const load = () => renderMail(<MailView view="inbox" />, "?compose=new");
  const write = async (text: string) => {
    const screen = await load();
    await field(screen, "text").change(text);
    return screen;
  };

  test("gives the same user the unsent mail and reply back, and keeps no copy", async () => {
    const inbox = await renderMail(<MailView view="inbox" />);
    await inbox.byTag("textarea")[0]?.change("Half a reply");
    await press(inbox, "Forward");
    await field(inbox, "text").change("Half a mail");
    await leavePage();
    expect(tabHolds("Half a reply")).toBe(true);

    const again = await renderMail(<MailView view="inbox" />);
    expect(tabHolds("Half a")).toBe(false);
    expect(again.byTag("textarea")[0]?.value).toBe("Half a reply");
    await press(again, "Forward");
    expect(field(again, "text").value).toBe("Half a mail");
  });

  test("keeps the text on screen while the session is lost", async () => {
    const screen = await write("Half a mail");
    await signInAs(screen, null);
    expect(field(screen, "text").value).toBe("Half a mail");
    await leavePage();
    expect(tabHolds("Half a mail")).toBe(true);
  });

  test("gives another person nothing, and drops the text", async () => {
    await write("Half a mail");
    await leavePage();
    nextUser("u-2");
    expect(field(await load(), "text").value).toBe("");
    // Nor does this person's page keep it for a third one.
    await leavePage();
    expect(tabHolds("Half a mail")).toBe(false);
  });

  test("does not bring a sent mail back", async () => {
    const screen = await write("A whole mail");
    await field(screen, "to").change("mert@korur.example");
    await submit(screen);
    await leavePage();
    expect(tabHolds("A whole mail")).toBe(false);
  });
});
