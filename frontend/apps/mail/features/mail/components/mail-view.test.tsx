import { afterEach, describe, expect, test } from "bun:test";
import { cleanup, type Screen } from "@oba/shared/testing/live-render";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import {
  mailRows,
  press,
  recipients,
  renderMail,
  restore,
  signInAs,
  toasts,
} from "../__tests__/harness";
import { changeMails, findMail } from "../__tests__/mail-store";

const { MailView } = await import("./mail-view");

afterEach(restore);

const subjects = [
  "SLA appendix before go-live",
  "Invitation: quarterly access review",
  "VPN drops every afternoon",
  "Can you approve the release notes?",
  "Atlas network check",
  "Two contracts end in January",
  "Call with Ege Medikal",
  "Your Mac needs an update",
];
const rows = (screen: Screen) =>
  mailRows(screen).map((row) => subjects.find((subject) => row.includes(subject)) ?? row);

describe("MailView", () => {
  test("puts the mail that waits for an answer above the other mail", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    expect(
      screen
        .byTag("h2")
        .slice(0, 2)
        .map((heading) => heading.text)
    ).toEqual(["Needs an answer4", "Other mail4"]);
    expect(rows(screen)).toEqual(subjects);
  });

  test("narrows the inbox to unread mail and back", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await screen.byAttribute("role", "radio")[1]?.click();
    await screen.settle();
    expect(rows(screen)).toEqual([
      "Invitation: quarterly access review",
      "VPN drops every afternoon",
    ]);
    await screen.byAttribute("role", "radio")[0]?.click();
    await screen.settle();
    expect(rows(screen)).toHaveLength(8);
  });

  test("marks the picked mail as the open one", async () => {
    const screen = await renderMail(<MailView view="inbox" />);
    await press(screen, "VPN drops every afternoon");
    const [open, ...others] = screen.byAttribute("aria-current", "true");
    expect(open?.text).toContain("Burak Öztürk, Marmara Tekstil");
    expect(others).toEqual([]);
  });

  test("a newer mail does not replace the mail the user is answering", async () => {
    const client = makeQueryClient();
    const screen = await renderMail(<MailView view="inbox" />, "", client);
    const heading = () => screen.byTag("h2").at(-1)?.text;
    const opened = heading();
    await screen.byTag("textarea")[0]?.change("Half a reply");
    const mail = findMail("atlas-sla");
    if (!mail) throw new Error("The sample has no first mail");
    changeMails([{ ...mail, id: "newer", date: "2099-01-01T08:00:00Z", subject: "Newer" }]);
    await screen.act(() => client.invalidateQueries());
    await screen.settle();
    expect(mailRows(screen)[0]).toContain("Newer");
    expect(heading()).toBe(opened);
    expect(screen.byTag("textarea")[0]?.value).toBe("Half a reply");

    // Once it has left the list, the first one stands open again.
    await press(screen, "Archive");
    expect(heading()).toBe("Newer");
  });

  test("another person who signs in sees nothing of the one before", async () => {
    const client = makeQueryClient();
    const screen = await renderMail(<MailView view="inbox" />, "?compose=new", client);
    await screen.byAttribute("name", "to")[0]?.change("mert@korur.example");
    await signInAs(screen, null);
    expect(screen.byAttribute("name", "to")[0]?.value).toBe("mert@korur.example");
    await signInAs(screen, "u-2");
    expect(recipients(screen)).toEqual([]);
    expect(toasts.map(({ text }) => text)).toEqual(["Another person is signed in now"]);
    const owners = client
      .getQueryCache()
      .getAll()
      .map(({ queryKey }) => queryKey[1]);
    expect(new Set(owners)).toEqual(new Set(["u-2/org-1"]));
  });

  test("searches with the text of the URL and says when nothing matches", async () => {
    const found = await renderMail(<MailView view="inbox" />, "?search=ege");
    expect(rows(found)).toEqual(["Two contracts end in January", "Call with Ege Medikal"]);
    await cleanup();
    const none = await renderMail(<MailView view="inbox" />, "?search=zzz");
    expect(none.text()).toContain("No mail matches your search.");
  });

  test("an empty folder says what will appear in it, and has no unread filter", async () => {
    const screen = await renderMail(<MailView view="archive" />);
    expect(screen.text()).toContain("Mail you archive appears here.");
    expect(screen.byAttribute("role", "radio")).toEqual([]);
  });

  test("names the recipient of a sent mail", async () => {
    const screen = await renderMail(<MailView view="sent" />);
    expect(screen.text()).toContain("To Selin Aksoy, Atlas Lojistik");
  });
});
