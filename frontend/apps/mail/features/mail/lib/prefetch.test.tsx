import { afterEach, describe, expect, setSystemTime, test } from "bun:test";
import { dehydrate, HydrationBoundary, type DehydratedState } from "@tanstack/react-query";
import { SidebarProvider } from "@oba/ui/sky/sidebar";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import type { Screen } from "@oba/shared/testing/live-render";
import { mailRows, press, renderMail, restore } from "../__tests__/harness";
import type { MailView as View } from "../schemas";
import { prefetchMailMenu, prefetchMails } from "./prefetch";

const { MailMenu } = await import("../components/mail-menu");
const { MailView } = await import("../components/mail-view");

afterEach(async () => {
  setSystemTime();
  await restore();
});

const OWNER = "u-1/org-1";

/** What the server sends for a page opened a little later, from the sample nobody changed. */
async function serverState(view: View): Promise<DehydratedState> {
  setSystemTime(new Date(Date.now() + 10_000));
  const queryClient = makeQueryClient();
  await prefetchMailMenu(queryClient, OWNER);
  await prefetchMails(queryClient, OWNER, { view, search: undefined }, null);
  setSystemTime();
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

describe("the prefetched sample", () => {
  test("never takes back what the user changed, in a new folder or in one seen before", async () => {
    const [inbox, archive] = [await serverState("inbox"), await serverState("archive")];
    const browser = makeQueryClient();

    const first = await renderMail(<Page view="inbox" state={inbox} />, "", browser);
    await press(first, INVITATION);
    // "Archive" is also a link of the menu, but only the button of the open mail is a button.
    await press(first, "Archive");
    expect(isListed(first)).toBe(false);
    await first.unmount();

    const second = await renderMail(<Page view="archive" state={archive} />, "", browser);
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
});
