import { afterEach, describe, expect, mock, test } from "bun:test";
import { useState } from "react";
import * as navigation from "@oba/shared/libs/i18n/navigation";
import type { Screen } from "@oba/shared/testing/live-render";
import { DraftsWithNewMail, mailRows, press, renderMail, restore } from "../__tests__/harness";

const opened: string[] = [];
const actual = { ...navigation };
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actual,
  useRouter: () => ({ push: (path: string) => opened.push(path) }),
}));
const { MailSearch } = await import("./mail-search");
const { MailView } = await import("./mail-view");
const { useMailParams } = await import("../hooks/use-mail-params");

/** The shell on the calendar; "Open inbox" is the moment the inbox pushed for "atlas" opens. */
function OnTheCalendar() {
  const [pathname, setPathname] = useState("/calendar");
  const [{ search }, setParams] = useMailParams();
  const arrive = () => {
    setPathname("/inbox");
    void setParams({ search: "atlas" });
  };
  return (
    <>
      <MailSearch pathname={pathname} />
      <button onClick={arrive}>Open inbox</button>
      <output data-search={search ?? ""} />
    </>
  );
}

afterEach(async () => {
  await restore();
  opened.length = 0;
});

/** Types a search and waits until the field hands it on. */
async function search(screen: Screen, text: string) {
  await screen.byAttribute("aria-label", "Search mail")[0]?.change(text);
  await screen.act(() => new Promise((resolve) => setTimeout(resolve, 600)));
  await screen.settle();
}

describe("MailSearch", () => {
  test("narrows the list in view and closes the open mail", async () => {
    const screen = await renderMail(
      <>
        <MailSearch pathname="/inbox" />
        <MailView view="inbox" />
      </>,
      "?mail=atlas-sla"
    );
    await search(screen, "ege");
    expect(mailRows(screen).length).toBeGreaterThan(0);
    expect(mailRows(screen).every((row) => /ege/i.test(row))).toBe(true);
    expect(screen.byAttribute("aria-current", "true")[0]?.text).toBe(mailRows(screen)[0]);
    expect(opened).toEqual([]);
  });

  test("closes a mail being written, whose text comes back later", async () => {
    const screen = await renderMail(
      <>
        <MailSearch pathname="/drafts" />
        <DraftsWithNewMail />
      </>,
      "?compose=new"
    );
    const subject = () => screen.byAttribute("name", "subject")[0]?.value;
    await screen.byAttribute("name", "subject")[0]?.change("Half written");
    await search(screen, "zzz");
    expect(subject()).toBeUndefined();
    await press(screen, "New mail");
    expect(subject()).toBe("Half written");
  });

  test("searches the inbox from the calendar", async () => {
    const screen = await renderMail(<MailSearch pathname="/calendar" />);
    await search(screen, "SLA & go-live");
    expect(opened).toEqual(["/inbox?search=SLA%20%26%20go-live"]);
  });

  test("keeps what was typed while the inbox opens, and searches all of it", async () => {
    const screen = await renderMail(<OnTheCalendar />);
    const field = () => screen.byAttribute("aria-label", "Search mail")[0];
    await search(screen, "atlas");
    await field()?.change("atlas go-");
    await press(screen, "Open inbox");
    expect(field()?.value).toBe("atlas go-");
    await search(screen, "atlas go-live");
    expect(field()?.value).toBe("atlas go-live");
    expect(screen.byTag("output")[0]?.attribute("data-search")).toBe("atlas go-live");
    expect(opened).toEqual(["/inbox?search=atlas"]);
  });
});
