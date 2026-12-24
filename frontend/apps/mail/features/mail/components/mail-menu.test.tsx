import { afterEach, describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { SkyLinkProps } from "@oba/ui/sky/app-shell";
import { SidebarProvider } from "@oba/ui/sky/sidebar";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import { MailMenu } from "./mail-menu";

afterEach(cleanup);

const PlainLink = ({ href, ...props }: SkyLinkProps) => <a href={href} {...props} />;

async function links(pathname: string) {
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" timeZone="UTC" messages={en}>
      <SidebarProvider>
        <MailMenu pathname={pathname} link={PlainLink} />
      </SidebarProvider>
    </NextIntlClientProvider>
  );
  await screen.settle();
  return screen.byTag("a");
}

describe("MailMenu", () => {
  test("links a new mail, every folder, the shared mailboxes and the calendar", async () => {
    const all = await links("/inbox");
    expect(all.map((link) => `${link.text} ${link.attribute("href")}`)).toEqual([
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
    const current = (await links("/calendar")).filter(
      (link) => link.attribute("aria-current") === "page"
    );
    expect(current.map((link) => link.text)).toEqual(["Calendar"]);
  });
});
