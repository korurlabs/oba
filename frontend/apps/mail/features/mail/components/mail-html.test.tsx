import { afterEach, describe, expect, test } from "bun:test";
import { GlobalRegistrator } from "@happy-dom/global-registrator";
import { changeMails, findMail } from "../__tests__/mail-store";
import { renderMail, restore } from "../__tests__/harness";
import { MailFolder, type Mail } from "../schemas";

// The test's document has no parser of its own, and the mail is read by one.
GlobalRegistrator.register();
const { DOMParser } = globalThis;
await GlobalRegistrator.unregister();
Object.assign(globalThis, { DOMParser });

const { MailView } = await import("./mail-view");
afterEach(restore);

async function open(changed: Partial<Mail>) {
  const mail = findMail("atlas-sla");
  if (!mail) throw new Error("The sample mail is gone");
  changeMails([{ ...mail, ...changed }]);
  return renderMail(<MailView view="inbox" />, "?mail=atlas-sla");
}

describe("a mail with a layout", () => {
  test("is shown in a frame that runs nothing and is a stranger to the page", async () => {
    const screen = await open({ html: "<p>Laid <b>out</b></p>", text: "Plain words" });
    const [frame, ...others] = screen.byTag("iframe");
    expect(others).toEqual([]);
    expect(frame?.attribute("sandbox")).toBe("allow-popups allow-popups-to-escape-sandbox");
    expect(frame?.attribute("referrerPolicy")).toBe("no-referrer");
    expect(frame?.attribute("title")).toBe("Text of the mail");
    expect(frame?.attribute("tabIndex")).toBe("0");
    expect(frame?.attribute("srcDoc")).toContain("<body><p>Laid <b>out</b></p></body>");
    expect(screen.text()).not.toContain("Plain words");
  });

  test("keeps it in the bin when it had not been blocked", async () => {
    const mail = { ...findMail("atlas-sla")!, html: "<p>Laid out</p>", isBlocked: false };
    changeMails([{ ...mail, folder: MailFolder.trash }]);
    const screen = await renderMail(<MailView view="trash" />);
    expect(screen.byTag("iframe")[0]?.attribute("srcDoc")).toContain("<p>Laid out</p>");
  });

  test("says that its pictures are hidden and why", async () => {
    const screen = await open({ html: "<img alt='Logo'>", hasBlockedImages: true });
    expect(screen.text()).toContain("Pictures in this mail are hidden");
  });
});

test("a mail without a layout is shown as text on the page", async () => {
  const screen = await open({ html: null, text: "Plain <b>words</b>" });
  expect(screen.byTag("iframe")).toEqual([]);
  expect(screen.text()).toContain("Plain <b>words</b>");
  expect(screen.text()).not.toContain("Pictures in this mail");
});
