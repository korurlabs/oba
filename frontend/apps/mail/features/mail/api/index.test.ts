import { describe, expect, test } from "bun:test";
import { isApiError } from "@oba/shared/api/axios";
import { SAMPLE_MAILS } from "../sample/sample-mails";
import { mailSchema } from "../schemas";
import { MAIL_NOT_FOUND } from "../lib/mail-problem";
import { getMail, getMailCounts, listMails, replyToMail, undoMailChange } from ".";

const idsOf = async (...request: Parameters<typeof listMails>) =>
  (await listMails(...request)).data?.map((mail) => mail.id);

describe("mail api on the sample mail", () => {
  test("every sample mail fits the contract", () => {
    for (const mail of SAMPLE_MAILS) expect(mailSchema.parse(mail)).toEqual(mail);
  });

  test("lists a folder newest first", async () => {
    expect(await idsOf({ view: "blocked" })).toEqual(["fake-atlas", "fake-parcel", "fake-invoice"]);
  });

  test("a shared mailbox lists its part of the inbox", async () => {
    expect(await idsOf({ view: "sales" })).toEqual(["contracts-ending", "ege-call"]);
  });

  test("a search looks in the organization, the subject and the text", async () => {
    expect(await idsOf({ view: "inbox", search: "marmara" })).toEqual([
      "marmara-vpn",
      "contracts-ending",
    ]);
    expect(await idsOf({ view: "inbox", search: "nothing like this" })).toEqual([]);
  });

  test("counts the unread inbox and everything in the other folders", async () => {
    expect((await getMailCounts()).data).toEqual({ inbox: 2, later: 0, drafts: 0, blocked: 3 });
  });

  test("refuses a mail that does not exist", async () => {
    const error = await getMail("gone").catch((refusal: unknown) => refusal);
    expect(isApiError(error, MAIL_NOT_FOUND)).toBe(true);
  });

  test.each([
    ["Approved, go ahead.\nAyla", "Approved, go ahead."],
    ["Yes.\nCan you call me?", "Yes."],
    ["Hi Ege,\n\nThe contract is signed.\nAyla", "The contract is signed."],
    ["Thank you,", "Thank you,"],
  ])("the list shows what the reply %j says", async (text, preview) => {
    const { data } = await replyToMail({ mailId: "ege-call", text, hasAttachment: false });
    expect((await listMails({ view: "sent" })).data?.[0]?.preview).toBe(preview);
    await undoMailChange(data?.undoToken ?? "");
  });
});
