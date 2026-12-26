import { afterEach, describe, expect, test } from "bun:test";
import type { SkyLinkProps } from "@oba/ui/sky/app-shell";
import { SidebarProvider } from "@oba/ui/sky/sidebar";
import { failRequests, Refusal } from "../__tests__/fake-api";
import { renderMail, restore } from "../__tests__/harness";
import { closedMailboxes } from "../__tests__/mail-routes";

const { MailMenu } = await import("./mail-menu");

afterEach(restore);

const PlainLink = ({ href, ...props }: SkyLinkProps) => <a href={href} {...props} />;

async function render(pathname: string) {
  return renderMail(
    <SidebarProvider>
      <MailMenu pathname={pathname} link={PlainLink} />
    </SidebarProvider>
  );
}

describe("MailMenu", () => {
  test("links a new mail, every folder, the shared mailboxes and the calendar", async () => {
    const links = (await render("/inbox")).byTag("a");
    expect(links.map((link) => `${link.text} ${link.attribute("href")}`)).toEqual([
      "New mail /inbox?compose=new",
      "Inbox /inbox",
      "Later /later",
      "Drafts /drafts",
      "Sent /sent",
      "Archive /archive",
      "Blocked /blocked",
      "Bin /trash",
      "info /info",
      "sales /sales",
      "Calendar /calendar",
    ]);
  });

  test("marks only the page in view", async () => {
    const current = (await render("/calendar")).byAttribute("aria-current", "page");
    expect(current.map((link) => link.text)).toEqual(["Calendar"]);
  });

  test("numbers the unread inbox and the blocked mail, and no empty folder", async () => {
    const screen = await render("/inbox");
    const badges = screen.byAttribute("data-slot", "sidebar-menu-badge");
    expect(badges.map((badge) => badge.text)).toEqual(["2", "3"]);
  });

  test("leaves out a shared mailbox the user is not in", async () => {
    closedMailboxes.add("info");
    const links = (await render("/inbox")).byTag("a").map((link) => link.text);
    expect(links).toContain("sales");
    expect(links).not.toContain("info");
  });

  test("leaves out the shared mailboxes when Mail refuses the user", async () => {
    failRequests("get /mail/messages", new Refusal(403, "APP_SEC_001"));
    const links = (await render("/inbox")).byTag("a").map((link) => link.text);
    expect(links).not.toContain("info");
    expect(links).not.toContain("sales");
  });
});
