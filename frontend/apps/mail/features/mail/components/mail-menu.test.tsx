import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";
import type { SkyLinkProps } from "@oba/ui/sky/app-shell";
import { SidebarProvider } from "@oba/ui/sky/sidebar";
import en from "@/locales/en.json";
import { MailMenu } from "./mail-menu";

const PlainLink = ({ href, ...props }: SkyLinkProps) => <a href={href} {...props} />;

function links(pathname: string): { href: string; current: boolean; text: string }[] {
  const markup = renderToStaticMarkup(
    <NextIntlClientProvider locale="en" timeZone="UTC" messages={en}>
      <SidebarProvider>
        <MailMenu pathname={pathname} link={PlainLink} />
      </SidebarProvider>
    </NextIntlClientProvider>
  );
  return [...markup.matchAll(/<a ([^>]*)>(.*?)<\/a>/g)].map(
    ([, attributes = "", content = ""]) => ({
      href: attributes.match(/href="([^"]*)"/)?.[1] ?? "",
      current: attributes.includes('aria-current="page"'),
      text: content.replace(/<[^>]*>/g, ""),
    })
  );
}

describe("MailMenu", () => {
  test("links a new mail, every folder, the shared mailboxes and the calendar", () => {
    expect(links("/inbox").map(({ text, href }) => `${text} ${href}`)).toEqual([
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

  test("marks only the page in view", () => {
    const current = links("/calendar").filter((link) => link.current);
    expect(current.map((link) => link.text)).toEqual(["Calendar"]);
  });
});
