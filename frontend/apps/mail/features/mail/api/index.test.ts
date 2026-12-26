import { afterEach, describe, expect, test } from "bun:test";
import { isApiError } from "@oba/shared/api/axios";
import { MAIL_NOT_FOUND } from "../lib/mail-problem";
import { isDangerous, mailSchema } from "../schemas";

// The harness puts the fake API behind the client.
await import("../__tests__/harness");
const { requests, resetFakeApi } = await import("../__tests__/fake-api");
const { resetMails } = await import("../__tests__/mail-store");
const { getMail, listMails, saveDraft, saveToDrive, uploadFile } = await import(".");

afterEach(() => {
  resetMails();
  resetFakeApi();
});

/** A mail as the API sends it, without the parts no server fills. */
const SENT_BY_SERVER = {
  id: "own.abc",
  folder: "inbox",
  mailbox: null,
  contact: { name: "", address: "deniz@korur.example" },
  isOutgoing: false,
  date: "2026-12-24T07:00:00Z",
  subject: "",
  preview: "",
  isUnread: true,
  answer: null,
  from: "own",
  text: "Hello",
  html: "<p>Hello</p>",
  hasBlockedImages: false,
  isCut: false,
  isAutomatic: false,
  attachments: [],
  isBlocked: false,
};

describe("mail api", () => {
  test("a mail needs only what the server fills, and a nameless sender is known by the address", () => {
    const mail = mailSchema.parse(SENT_BY_SERVER);
    expect(mail.contact).toEqual({
      name: "deniz@korur.example",
      organization: null,
      address: "deniz@korur.example",
    });
    expect(mail).toMatchObject({
      needsAnswer: false,
      summary: null,
      preparedReply: null,
      invitation: null,
      block: null,
    });
  });

  test("a mail in the bin is dangerous unless the server says that it was not blocked", () => {
    const unmarked: Record<string, unknown> = { ...SENT_BY_SERVER, folder: "trash" };
    delete unmarked.isBlocked;
    expect(isDangerous(mailSchema.parse({ ...unmarked, isBlocked: false }))).toBe(false);
    expect(isDangerous(mailSchema.parse({ ...unmarked, isBlocked: true }))).toBe(true);
    expect(isDangerous(mailSchema.parse(unmarked))).toBe(true);
  });

  test("an invitation for whole days keeps its days", () => {
    const invitation = {
      isAllDay: true,
      startsAt: null,
      endsAt: null,
      startDate: "2026-12-28",
      endDate: "2026-12-29",
      isFree: true,
    };
    expect(mailSchema.parse({ ...SENT_BY_SERVER, invitation }).invitation).toMatchObject({
      isAllDay: true,
      startDate: "2026-12-28",
      endDate: "2026-12-29",
    });
  });

  test("asks for a mail in the time zone of the browser", async () => {
    await getMail("access-review");
    const { timeZone } = Intl.DateTimeFormat().resolvedOptions();
    expect(requests.at(-1)?.params).toEqual({ timeZone });
  });

  test("refuses a mail that does not exist", async () => {
    const error = await getMail("gone").catch((refusal: unknown) => refusal);
    expect(isApiError(error, MAIL_NOT_FOUND)).toBe(true);
  });

  test("cuts a search to the length the API takes", async () => {
    await listMails({ view: "inbox", search: "a".repeat(300) });
    expect(requests[0]?.params.search).toHaveLength(200);
  });

  test("ids go into the path encoded, and Drive gets the file in no folder", async () => {
    await saveToDrive({ mailId: "atlas-sla", fileId: "a/b" });
    expect(requests[0]?.line).toBe("post /mail/messages/atlas-sla/attachments/a%2Fb/drive");
    expect(requests[0]?.body).toEqual({ folderId: null });
  });

  test("a file goes up in the part the API reads", async () => {
    const file = new File(["12345"], "a.txt", { type: "text/plain" });
    const { data } = await uploadFile(file, new AbortController().signal);
    expect(data).toEqual({
      id: "upload-a.txt",
      name: "a.txt",
      contentType: file.type,
      size: file.size,
    });
  });

  test("a draft says that it is not sent", async () => {
    const values = { from: "own" as const, to: [], cc: [], subject: "", text: "Half" };
    await saveDraft({ ...values, draftId: null, attachments: [] });
    expect(requests[0]?.body).toMatchObject({ sendId: null, text: "Half" });
  });

  test("a file goes along by its id and name, without the size the page counts in", async () => {
    const values = { from: "own" as const, to: [], cc: [], subject: "", text: "Half" };
    const file = { id: "upload-a.txt", name: "a.txt", contentType: "text/plain", size: 5 };
    await saveDraft({ ...values, draftId: null, attachments: [file] });
    const sent = { id: "upload-a.txt", name: "a.txt", contentType: "text/plain" };
    expect((requests[0]?.body as { attachments: unknown[] }).attachments).toEqual([sent]);
  });
});
