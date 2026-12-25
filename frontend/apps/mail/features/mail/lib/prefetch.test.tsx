import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { dehydrate, HydrationBoundary, type DehydratedState } from "@tanstack/react-query";
import { SidebarProvider } from "@oba/ui/sky/sidebar";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import type { Screen } from "@oba/shared/testing/live-render";
import { mailRows, press, renderMail, restore } from "../__tests__/harness";
import { failRequests } from "../__tests__/fake-api";
import type { MailView as View } from "../schemas";
import { mailQuery } from "./mail-queries";
import { prefetchMailMenu, prefetchMails } from "./prefetch";

const { MailMenu } = await import("../components/mail-menu");
const { MailView } = await import("../components/mail-view");

afterEach(restore);

const OWNER = "u-1/org-1";

/** What the server sends for a page. */
async function serverState(view: View): Promise<DehydratedState> {
  const queryClient = makeQueryClient();
  await prefetchMailMenu(queryClient, OWNER);
  await prefetchMails(queryClient, OWNER, { view, search: undefined, unreadOnly: false }, null);
  return dehydrate(queryClient);
}

function Page({ view, state }: { view: View; state: DehydratedState }) {
  return (
    <HydrationBoundary state={state}>
      <SidebarProvider>
        <MailMenu
          pathname={`/${view}`}
          link={({ href, ...props }) => <a href={href} {...props} />}
        />
      </SidebarProvider>
      <MailView view={view} />
    </HydrationBoundary>
  );
}

const INVITATION = "Invitation: quarterly access review";
const isListed = (screen: Screen) => mailRows(screen).some((row) => row.includes(INVITATION));

describe("the prefetched mail", () => {
  test("shows a change in the folder opened after it, and an older page does not take it back", async () => {
    const inbox = await serverState("inbox");
    const browser = makeQueryClient();

    const first = await renderMail(<Page view="inbox" state={inbox} />, "", browser);
    await press(first, INVITATION);
    // "Archive" is also a link of the menu, but only the button of the open mail is a button.
    await press(first, "Archive");
    expect(isListed(first)).toBe(false);
    await first.unmount();

    const second = await renderMail(
      <Page view="archive" state={await serverState("archive")} />,
      "",
      browser
    );
    expect(isListed(second)).toBe(true);
    await second.unmount();

    const back = await renderMail(<Page view="inbox" state={inbox} />, "", browser);
    expect(isListed(back)).toBe(false);
    // The archived mail was one of the two unread ones.
    expect(back.text()).toContain("Inbox1");
  });

  test("is there before the browser has asked for anything", async () => {
    const state = await serverState("inbox");
    // The counts, the two shared mailboxes, the list and its first mail.
    expect(state.queries.map((query) => query.state.status)).toEqual(
      Array.from({ length: 5 }, () => "success")
    );
  });

  test("leaves an invitation to the browser, which knows the user's time zone", async () => {
    const filter = { view: "inbox", search: undefined, unreadOnly: false } as const;
    const isSent = async (mailId: string) => {
      const queryClient = makeQueryClient();
      await prefetchMails(queryClient, OWNER, filter, mailId);
      return queryClient.getQueryData(mailQuery(OWNER, mailId).queryKey) !== undefined;
    };
    expect(await isSent("release-notes")).toBe(true);
    expect(await isSent("access-review")).toBe(false);
  });

  test("fails without breaking the page, and logs no request", async () => {
    const log = spyOn(console, "error").mockImplementation(() => undefined);
    failRequests("get /mail", "offline");
    expect((await serverState("inbox")).queries).toEqual([]);
    for (const [, reason] of log.mock.calls) expect(typeof reason).toBe("string");
    expect(log).toHaveBeenCalledTimes(4);
    log.mockRestore();
  });
});
