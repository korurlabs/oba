import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import type { Screen } from "@oba/shared/testing/live-render";
import { SidebarProvider } from "@oba/ui/sky/sidebar";
import { allowRequests, failRequests, Refusal, requests } from "../__tests__/fake-api";
import { mailRows, press, renderMail, restore, toasts } from "../__tests__/harness";
import { closedMailboxes, setPageSize } from "../__tests__/mail-routes";
import { changeMails, findMail } from "../__tests__/mail-store";
import type { MailFolder } from "../schemas";

const { MailMenu } = await import("./mail-menu");
const { MailView } = await import("./mail-view");

afterEach(restore);

const NO_MAIL = "Mail that arrives appears here.";

describe("a list that cannot be loaded", () => {
  test.each([
    ["offline", "There is no connection"],
    [new Refusal(502, "STW_UPS_001"), "The mail server does not answer"],
    [new Refusal(503, "MAIL_UPS_001"), "The mail server does not answer"],
    [new Refusal(404, "STW_NOT_001"), "Your account has no mailbox yet"],
    [new Refusal(401, "GEN_AUT_001"), "Mail does not accept your sign-in"],
  ] as const)("says why for %o, and never that there is no mail", async (failure, title) => {
    failRequests("get /mail/messages", failure);
    const screen = await renderMail(<MailView view="inbox" />);
    expect(screen.byAttribute("role", "alert")[0]?.text).toContain(title);
    expect(screen.text()).not.toContain(NO_MAIL);
  });

  test("a failed refresh keeps the mail on screen and says it may be old", async () => {
    const client = makeQueryClient();
    const screen = await renderMail(<MailView view="inbox" />, "", client);
    failRequests("get /mail/messages", "offline");
    await screen.act(() => void client.invalidateQueries());
    await screen.settle();
    expect(mailRows(screen)).toHaveLength(8);
    expect(screen.text()).toContain("This may be out of date");
    allowRequests();
    await press(screen, "Try again");
    expect(screen.text()).not.toContain("This may be out of date");
  });
});

describe("older mail", () => {
  const more = (screen: Screen) => press(screen, "Show older mail");

  test("loads page by page until there is none", async () => {
    setPageSize(3);
    const screen = await renderMail(<MailView view="inbox" />);
    expect(mailRows(screen)).toHaveLength(3);
    await more(screen);
    expect(mailRows(screen)).toHaveLength(6);
    await more(screen);
    expect(mailRows(screen)).toHaveLength(8);
    expect(screen.text()).not.toContain("Show older mail");
  });

  test("starts from the top when the mail it continues after has left the list", async () => {
    setPageSize(3);
    const screen = await renderMail(<MailView view="inbox" />);
    const last = requests.length;
    changeMails([], ["marmara-vpn"]);
    await more(screen);
    expect(screen.text()).not.toContain("Older mail could not be loaded.");
    expect(mailRows(screen).join()).not.toContain("VPN drops every afternoon");
    expect(requests.length).toBeGreaterThan(last + 1);
    await more(screen);
    expect(mailRows(screen)).toHaveLength(6);
  });

  test("says when it could not be loaded, beside the mail that was", async () => {
    setPageSize(3);
    const screen = await renderMail(<MailView view="inbox" />);
    failRequests("get /mail/messages", "offline");
    await more(screen);
    expect(mailRows(screen)).toHaveLength(3);
    expect(screen.text()).toContain("Older mail could not be loaded.");
    allowRequests();
    await more(screen);
    expect(mailRows(screen)).toHaveLength(6);
  });

  test("an empty unread list says that only the loaded mail was looked at", async () => {
    setPageSize(1);
    const screen = await renderMail(<MailView view="inbox" />, "?filter=unread");
    expect(screen.text()).toContain("None of the mail loaded so far is unread.");
  });
});

describe("a mail that changed elsewhere", () => {
  test("disappears from the screen when it is gone", async () => {
    const client = makeQueryClient();
    const screen = await renderMail(<MailView view="inbox" />, "?mail=ege-call", client);
    expect(screen.text()).toContain("They want to renew");
    changeMails([], ["ege-call"]);
    await screen.act(() => void client.invalidateQueries());
    await screen.settle();
    expect(screen.text()).not.toContain("They want to renew");
    expect(screen.text()).toContain("This mail is no longer there");
  });

  test("disappears from the screen when it was deleted, which the server answers with the bin", async () => {
    const client = makeQueryClient();
    const screen = await renderMail(<MailView view="inbox" />, "?mail=ege-call", client);
    const mail = findMail("ege-call");
    if (!mail) throw new Error("The sample has no mail ege-call");
    changeMails([{ ...mail, folder: "trash" as MailFolder }]);
    await screen.act(() => void client.invalidateQueries());
    await screen.settle();
    expect(screen.text()).not.toContain("They want to renew");
    expect(screen.text()).toContain("This mail is no longer there");
  });

  test("a delete of a mail that was deleted elsewhere says so and leaves the screen", async () => {
    const log = spyOn(console, "error").mockImplementation(() => undefined);
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-sla");
    const mail = findMail("atlas-sla");
    if (!mail) throw new Error("The sample has no mail atlas-sla");
    changeMails([{ ...mail, folder: "trash" as MailFolder }]);
    await press(screen, "Delete");
    expect(toasts.map((toast) => toast.text)).toEqual(["This mail is in the bin already."]);
    expect(screen.text()).not.toContain("Our legal team wants it on file");
    log.mockRestore();
  });

  test("opened by its link after it was deleted, says that it is no longer there", async () => {
    const mail = findMail("atlas-sla");
    if (!mail) throw new Error("The sample has no mail atlas-sla");
    changeMails([{ ...mail, folder: "trash" as MailFolder }]);
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-sla");
    expect(screen.text()).toContain("This mail is no longer there");
    expect(screen.text()).not.toContain("This could not be loaded");
    expect(screen.text()).not.toContain("Our legal team wants it on file");
  });

  test("a change of a mail that is gone says so", async () => {
    const log = spyOn(console, "error").mockImplementation(() => undefined);
    const screen = await renderMail(<MailView view="inbox" />);
    changeMails([], ["atlas-sla"]);
    await press(screen, "Archive");
    expect(toasts.map((toast) => toast.text)).toEqual(["This mail is no longer there"]);
    expect(mailRows(screen)).toHaveLength(7);
    log.mockRestore();
  });
});

describe("shared mailboxes", () => {
  const menu = (client = makeQueryClient()) =>
    renderMail(
      <SidebarProvider>
        <MailMenu pathname="/inbox" link={({ href, ...props }) => <a href={href} {...props} />} />
      </SidebarProvider>,
      "",
      client
    );

  test("the menu leaves out the one the user is not in, and the heading without any", async () => {
    closedMailboxes.add("sales");
    const one = await menu();
    expect(one.text()).toContain("info");
    expect(one.text()).not.toContain("sales");
    await one.unmount();
    closedMailboxes.add("info");
    expect((await menu()).text()).not.toContain("Shared");
  });

  test("a mailbox stays in the menu when nobody can tell whether the user is in it", async () => {
    failRequests("get /mail/messages", new Refusal(502, "STW_UPS_001"));
    expect((await menu()).text()).toContain("sales");
  });

  test("an invitation in one is replied to, because only the user's own can be accepted", async () => {
    const invitation = findMail("access-review");
    if (!invitation) throw new Error("The sample has no invitation");
    changeMails([{ ...invitation, mailbox: "info" }]);
    const screen = await renderMail(<MailView view="info" />, "?mail=access-review");
    expect(screen.byText("Accept")).toBeNull();
    expect(screen.byTag("textarea")).toHaveLength(1);
  });
});

test("a blocked mail without evidence shows its sender and plain text, and no link", async () => {
  const blocked = findMail("fake-atlas");
  if (!blocked) throw new Error("The sample has no blocked mail");
  changeMails([{ ...blocked, block: null, text: "Pay at https://bad.example now" }]);
  const screen = await renderMail(<MailView view="blocked" />);
  expect(screen.text()).toContain("finance@atlaslojistlk.example");
  expect(screen.text()).toContain("Pay at https://bad.example now");
  expect(screen.byTag("a")).toEqual([]);
  expect(screen.text()).toContain("Delete");
});

test.each([true, false])("a blocked mail whose text the server cut says so: %p", async (isCut) => {
  const blocked = findMail("fake-atlas");
  if (!blocked) throw new Error("The sample has no blocked mail");
  changeMails([{ ...blocked, block: null, isCut }]);
  const screen = await renderMail(<MailView view="blocked" />);
  const note = "This mail is very long. Only the first part is shown.";
  expect(screen.text().includes(note)).toBe(isCut);
});
