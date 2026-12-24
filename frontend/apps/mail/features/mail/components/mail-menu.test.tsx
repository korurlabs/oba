import { afterEach, describe, expect, test } from "bun:test";
import { cleanup } from "@oba/shared/testing/live-render";
import type { SkyLinkProps } from "@oba/ui/sky/app-shell";
import { SidebarProvider } from "@oba/ui/sky/sidebar";
import { renderMail } from "../__tests__/harness";

const { MailMenu } = await import("./mail-menu");

afterEach(cleanup);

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
});
