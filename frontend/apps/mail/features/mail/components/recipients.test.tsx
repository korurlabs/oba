import { afterEach, describe, expect, test } from "bun:test";
import type { Screen } from "@oba/shared/testing/live-render";
import { requests } from "../__tests__/fake-api";
import { leavePage, press, recipients, renderMail, restore, toasts } from "../__tests__/harness";
import { changeMails, findMail } from "../__tests__/mail-store";

const { MailView } = await import("./mail-view");

afterEach(restore);

const SEND = "post /mail/messages";
const REPLY = "post /mail/messages/atlas-network/reply";

const field = (screen: Screen, name: string) => {
  const [handle] = screen.byAttribute("name", name);
  if (!handle) throw new Error(`The form has no field "${name}"`);
  return handle;
};
const submit = async (screen: Screen) => {
  await screen.byTag("form")[0]?.submit();
  await screen.settle();
};
const exactButton = (screen: Screen, words: string) => {
  const found = screen.byTag("button").filter((handle) => handle.text === words);
  if (found.length !== 1) throw new Error(`Found ${found.length} buttons "${words}"`);
  return found[0]!;
};
const bodies = (line: string) =>
  requests.filter((request) => request.line === line).map(({ body }) => body as object);

const kerem = { name: "Kerem Aydın", organization: null, address: "kerem@korur.example" };
const ayla = { name: "Ayla Demir", organization: null, address: "ayla@korur.example" };
const mert = { name: "Mert Yıldız", organization: null, address: "mert@korur.example" };
const selin = { name: "Selin Aksoy", organization: null, address: "selin@korur.example" };
const deniz = { name: "Deniz Yılmaz", organization: null, address: "deniz@korur.example" };

/** The mail Kerem wrote to Ayla, Mert and Selin, with Deniz in Cc. */
function withEverybody(replyTo = [kerem]) {
  const mail = findMail("atlas-network");
  if (!mail) throw new Error("The sample has no mail to answer");
  changeMails([
    {
      ...mail,
      to: [ayla, mert, selin],
      cc: [deniz],
      replyTo,
      replyAll: { to: [...replyTo, mert, selin], cc: [deniz] },
    },
  ]);
}

describe("addresses of a new mail", () => {
  test("become chips at a comma, a semicolon or a space, and a pasted list gives several", async () => {
    const screen = await renderMail(<MailView view="sent" />, "?compose=new");
    await field(screen, "to").change("mert@korur.example;");
    await field(screen, "to").change("Selin <selin@korur.example>,");
    await field(screen, "to").change("MERT@korur.example ");
    expect(recipients(screen)).toEqual(["mert@korur.example", "selin@korur.example"]);
    expect(field(screen, "to").value).toBe("");
  });

  test("Backspace in the empty field selects the last chip first, then removes it", async () => {
    const screen = await renderMail(<MailView view="sent" />, "?compose=new");
    await field(screen, "to").change("mert@korur.example, selin@korur.example,");
    await field(screen, "to").keyDown("Backspace");
    expect(recipients(screen)).toEqual(["mert@korur.example", "selin@korur.example"]);
    await field(screen, "to").keyDown("Backspace");
    expect(recipients(screen)).toEqual(["mert@korur.example"]);
  });

  test("go to To and Cc as lists, the typed one included", async () => {
    const screen = await renderMail(<MailView view="sent" />, "?compose=new");
    expect(screen.byAttribute("name", "cc")).toEqual([]);
    await field(screen, "to").change("mert@korur.example,");
    await field(screen, "to").change("selin@korur.example");
    await press(screen, "Add Cc");
    await field(screen, "cc").change("deniz@korur.example");
    await field(screen, "text").change("Hi all");
    await submit(screen);
    expect(bodies(SEND)[0]).toMatchObject({
      to: ["mert@korur.example", "selin@korur.example"],
      cc: ["deniz@korur.example"],
    });
  });

  test("typed without a separator in To and Cc stay typed over a new load of the page", async () => {
    const before = await renderMail(<MailView view="sent" />, "?compose=new");
    await field(before, "to").change("mert@korur.example,");
    await field(before, "to").change("selin@korur");
    await press(before, "Add Cc");
    await field(before, "cc").change("deniz@korur.example");
    await leavePage();

    const screen = await renderMail(<MailView view="sent" />, "?compose=new");
    expect(recipients(screen)).toEqual(["mert@korur.example"]);
    expect(field(screen, "to").value).toBe("selin@korur");
    expect(field(screen, "cc").value).toBe("deniz@korur.example");
  });

  test("a draft with people in Cc opens with the Cc row", async () => {
    const mail = findMail("atlas-network");
    if (!mail) throw new Error("The sample has no mail");
    changeMails([{ ...mail, folder: "drafts", isOutgoing: true, to: [mert], cc: [deniz] }]);
    const screen = await renderMail(<MailView view="drafts" />, "?mail=atlas-network");
    expect(recipients(screen)).toEqual(["mert@korur.example", "deniz@korur.example"]);
    expect(screen.byAttribute("name", "cc")).toHaveLength(1);
  });
});

describe("the people of an open mail", () => {
  test("are named in one line that opens the whole To and Cc lists", async () => {
    withEverybody();
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    const line = exactButton(screen, "to Ayla Demir, Mert Yıldız and 2 others");
    expect(line.attribute("aria-expanded")).toBe("false");
    await line.click();
    await screen.settle();
    expect(screen.text()).toContain("ToAyla Demir <ayla@korur.example>");
    expect(screen.text()).toContain("CcDeniz Yılmaz <deniz@korur.example>");
  });

  test("are not named for a server that does not give them", async () => {
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    expect(screen.text()).not.toContain("others");
    expect(screen.byTag("button").some((handle) => handle.text === "Reply to all")).toBe(false);
  });
});

describe("a reply to all", () => {
  test("is a choice next to the plain reply, which stays the default", async () => {
    withEverybody();
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    expect(screen.text()).toContain("Your reply to Kerem Aydın");
    await exactButton(screen, "Reply to all").click();
    await screen.settle();
    expect(screen.text()).toContain(
      "Your reply to Kerem Aydın, Mert Yıldız, Selin Aksoy, and Deniz Yılmaz"
    );
    await screen.byTag("textarea")[0]?.change("Thanks!");
    await submit(screen);
    expect(bodies(REPLY)[0]).toMatchObject({ text: "Thanks!", replyAll: true });
  });

  test("is another mail than the plain reply, so it is sent under a new id", async () => {
    withEverybody();
    const { failRequests, allowRequests, Refusal } = await import("../__tests__/fake-api");
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    await screen.byTag("textarea")[0]?.change("Thanks!");
    failRequests(REPLY, new Refusal(502, "MAIL_UPS_002"));
    await submit(screen);
    allowRequests();
    await exactButton(screen, "Reply to all").click();
    await submit(screen);
    const [first, second] = bodies(REPLY) as { sendId: string; replyAll: boolean }[];
    expect(first?.replyAll).toBe(false);
    expect(second?.replyAll).toBe(true);
    expect(second?.sendId).not.toBe(first?.sendId);
  });

  test("is not offered when it reaches nobody else, and a different reply address is named", async () => {
    const mail = findMail("atlas-network");
    if (!mail) throw new Error("The sample has no mail to answer");
    const desk = { name: "Kerem Aydın", organization: null, address: "desk@korur.example" };
    changeMails([
      { ...mail, to: [ayla], cc: [], replyTo: [desk], replyAll: { to: [desk], cc: [] } },
    ]);
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    expect(screen.byTag("button").some((handle) => handle.text === "Reply to all")).toBe(false);
    expect(screen.text()).toContain("Your reply to Kerem Aydın (desk@korur.example)");
  });

  test("refused for an invalid reply address names the addresses the sender gave", async () => {
    const desk = { name: "Kerem Aydın", organization: null, address: "desk@korur.example" };
    const sales = { name: "Sales", organization: null, address: "sales@korur.example" };
    withEverybody([desk, sales]);
    const { failRequests, Refusal } = await import("../__tests__/fake-api");
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    await screen.byTag("textarea")[0]?.change("Thanks!");
    failRequests(REPLY, new Refusal(422, "MAIL_VAL_004"));
    await submit(screen);
    expect(toasts.map(({ text }) => text)).toEqual([
      "This person's reply addresses cannot receive mail: desk@korur.example, sales@korur.example",
    ]);
  });

  test("refused for an invalid address without a reply address of its own gives the general text", async () => {
    withEverybody();
    const { failRequests, Refusal } = await import("../__tests__/fake-api");
    const screen = await renderMail(<MailView view="inbox" />, "?mail=atlas-network");
    await screen.byTag("textarea")[0]?.change("Thanks!");
    failRequests(REPLY, new Refusal(422, "MAIL_VAL_004"));
    await submit(screen);
    expect(toasts.map(({ text }) => text)).toEqual(["This is not a full mail address."]);
  });
});
