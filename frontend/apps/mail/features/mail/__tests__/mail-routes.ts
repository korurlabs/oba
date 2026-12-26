import {
  LONGEST,
  MailAnswer,
  MailFolder,
  type Attachment,
  type Mail,
  type MailView,
  type SentAnswer,
  type SentReply,
  type WrittenMail,
} from "../schemas";
import { Refusal, type Route } from "./refusal";
import { changeMails, findContact, findMail, findMails, newMailId, undoChange } from "./mail-store";

/** How many mails a page of the list has here, when the request names no number. */
const pageSize = { current: 50 };
export function setPageSize(size: number): void {
  pageSize.current = size;
}

/** The shared mailboxes the user of the test is not in. */
export const closedMailboxes = new Set<string>();

/** What a received file holds, by its id; any other file holds a line that names it. */
export const fileContents = new Map<string, string>();

/** What was sent under an id, so a second request sends nothing. */
const sent = new Map<string, SentAnswer>();

/** How often a file of each name was uploaded; like the server, each upload gets an id of its own. */
const uploaded = new Map<string, number>();

export function resetMailRoutes(): void {
  pageSize.current = 50;
  closedMailboxes.clear();
  fileContents.clear();
  sent.clear();
  lateRefusals.length = 0;
  uploaded.clear();
}

const GONE = new Refusal(404, "MAIL_NOT_001");

/** Answers with one mail, or as the server does for one that is gone. */
function withMail(mailId: string | undefined, answer: (mail: Mail) => unknown): unknown {
  const mail = findMail(mailId ?? "");
  return mail ? answer(mail) : GONE;
}

const changeMail = (mailId: string | undefined, change: Partial<Mail>) =>
  withMail(mailId, (mail) => ({ undoToken: changeMails([{ ...mail, ...change }]) }));

function answerList(params: Record<string, string>) {
  const view = params.view as MailView;
  if (closedMailboxes.has(view)) return new Refusal(404, "STW_NOT_001");
  const all = findMails(view, params.search ?? "").filter(
    ({ isUnread }) => !params.unreadOnly || isUnread
  );
  const last = params.before ? all.findIndex(({ id }) => id === params.before) : -1;
  if (params.before && last < 0) return new Refusal(404, "STW_NOT_002");
  const rest = all.slice(last + 1);
  const limit = Number(params.limit ?? pageSize.current);
  return { items: rest.slice(0, limit), hasOlder: rest.length > limit };
}

/** The first line that says something, so a greeting ("Hi Ayla,") is skipped. */
function previewOf(text: string): string {
  const [first = "", second] = text.split("\n").filter((line) => line.trim() !== "");
  const isGreeting = first.trimEnd().endsWith(",");
  return (isGreeting && second !== undefined ? second : first).slice(0, 80);
}

const toAttachments = (files: { id: string; name: string; contentType: string }[]): Attachment[] =>
  files.map((file) => ({ ...file, size: 1000 }));

/** Like the server, a draft names its files as parts of its own message, not by the uploaded ids. */
const asParts = (draftId: string, files: { id: string; name: string; contentType: string }[]) =>
  toAttachments(files.map((file, index) => ({ ...file, id: `${draftId}-part-${index + 1}` })));

/** Like the server, a draft keeps its text, address and subject without the white space around them. */
function toDraft({
  from,
  to: written,
  cc: copied = [],
  subject: titled,
  text: typed,
  attachments,
}: WrittenMail): Mail {
  const id = newMailId();
  const contactOf = (address: string) =>
    findContact(address) ?? { name: address, organization: null, address };
  const to = written.map((address) => address.trim());
  const subject = titled.trim();
  const text = typed.trim();
  return {
    id,
    folder: MailFolder.drafts,
    mailbox: null,
    from,
    contact: contactOf(to[0] ?? ""),
    to: to.map(contactOf),
    cc: copied.map(contactOf),
    isOutgoing: true,
    date: new Date().toISOString(),
    subject,
    preview: previewOf(text),
    isUnread: false,
    needsAnswer: false,
    answer: null,
    text,
    isCut: false,
    html: null,
    hasBlockedImages: false,
    isAutomatic: false,
    summary: null,
    attachments: asParts(id, attachments),
    preparedReply: null,
    invitation: null,
    block: null,
  };
}

function answerDraft(written: WrittenMail) {
  if (written.draftId && !findMail(written.draftId)) return GONE;
  const draft = toDraft(written);
  const undoToken = changeMails([draft], written.draftId ? [written.draftId] : []);
  return { draftId: draft.id, undoToken };
}

/** Addresses the server finds out about after the others already have the mail. */
export const lateRefusals: string[] = [];

/** What keeps a mail to this address from being sent, if anything does. */
function refusalOf(address: string): SentAnswer | null {
  const refused = { undoToken: null, refusedRecipients: [address] };
  // The server's hourly limit belongs to the mailbox, so it names no address.
  if (address.startsWith("limited@")) {
    return { undoToken: null, refusedRecipients: [], outcome: "limitReached" };
  }
  if (address.endsWith("@outside.example")) return { ...refused, outcome: "recipientOutside" };
  return address.startsWith("ghost@") ? { ...refused, outcome: "recipientRefused" } : null;
}

/** Sends once per id, as the server does, and refuses what it refuses. */
function sendOnce(
  { sendId, text }: { sendId?: string | null; text: string },
  to: string[],
  send: () => string
): unknown {
  if (!sendId || text.length > LONGEST.text) return new Refusal(422, "GEN_VAL_001");
  if (to.some((address) => !address.includes("@"))) return new Refusal(422, "MAIL_VAL_004");
  const refusal = to.map(refusalOf).find((found) => found !== null);
  if (refusal) return refusal;
  const answer = sent.get(sendId) ?? {
    undoToken: send(),
    outcome: "sent",
    refusedRecipients: [...lateRefusals],
  };
  sent.set(sendId, answer);
  return answer;
}

function answerSend(mail: WrittenMail & { sendId: string }) {
  return sendOnce(mail, mail.to, () => {
    const draft = toDraft(mail);
    // The draft comes first, so the undo gives the text back.
    changeMails([draft], mail.draftId ? [mail.draftId] : []);
    return changeMails([{ ...draft, folder: MailFolder.sent }]);
  });
}

function answerReply(mail: Mail, reply: SentReply) {
  return sendOnce(reply, [mail.contact.address], () =>
    changeMails([
      { ...mail, answer: MailAnswer.replied, needsAnswer: false },
      {
        ...mail,
        id: newMailId(),
        folder: MailFolder.sent,
        mailbox: null,
        isOutgoing: true,
        isUnread: false,
        needsAnswer: false,
        date: new Date().toISOString(),
        subject: mail.subject.startsWith("Re: ") ? mail.subject : `Re: ${mail.subject}`,
        preview: previewOf(reply.text),
        text: reply.text,
        summary: null,
        attachments: toAttachments(reply.attachments),
        preparedReply: null,
      },
    ])
  );
}

function answerUpload(form: FormData) {
  const file = form.get("file");
  if (!(file instanceof File)) return new Refusal(422, "MAIL_VAL_006");
  const count = (uploaded.get(file.name) ?? 0) + 1;
  uploaded.set(file.name, count);
  const id = count === 1 ? `upload-${file.name}` : `upload-${file.name}-${count}`;
  return { id, name: file.name, contentType: file.type, size: file.size };
}

function answerCounts() {
  const own = (folder: MailFolder) => findMails(folder, "");
  return {
    inbox: own("inbox").filter((mail) => mail.isUnread).length,
    later: own("later").length,
    drafts: own("drafts").length,
    blocked: own("blocked").length,
  };
}

/** Mail's part of the API, on the sample mail in memory. */
export const MAIL_ROUTES: Route[] = [
  ["get", /^\/mail\/counts$/, answerCounts],
  ["get", /^\/mail\/messages$/, ({ params }) => answerList(params)],
  ["get", /^\/mail\/messages\/([^/]+)$/, ({ ids }) => withMail(ids[0], (mail) => mail)],
  [
    "delete",
    /^\/mail\/messages\/([^/]+)$/,
    ({ ids }) =>
      withMail(ids[0], ({ folder }) =>
        folder === MailFolder.trash
          ? new Refusal(422, "MAIL_VAL_010")
          : changeMail(ids[0], {
              folder: MailFolder.trash,
              isBlocked: folder === MailFolder.blocked,
            })
      ),
  ],
  [
    "post",
    /^\/mail\/messages\/([^/]+)\/move$/,
    ({ ids, body }) => changeMail(ids[0], body as { folder: MailFolder }),
  ],
  [
    "post",
    /^\/mail\/messages\/([^/]+)\/read$/,
    ({ ids }) => changeMail(ids[0], { isUnread: false }),
  ],
  [
    "post",
    /^\/mail\/messages\/([^/]+)\/invitation-answer$/,
    ({ ids, body }) =>
      changeMail(ids[0], { ...(body as { answer: MailAnswer }), needsAnswer: false }),
  ],
  [
    "post",
    /^\/mail\/messages\/([^/]+)\/reply$/,
    ({ ids, body }) => withMail(ids[0], (mail) => answerReply(mail, body as SentReply)),
  ],
  [
    "post",
    /^\/mail\/messages\/([^/]+)\/attachments\/([^/]+)\/drive$/,
    ({ ids }) => withMail(ids[0], () => ({ documentId: "document-1" })),
  ],
  [
    "post",
    /^\/mail\/messages$/,
    ({ body }) => answerSend(body as WrittenMail & { sendId: string }),
  ],
  ["post", /^\/mail\/attachments$/, ({ body }) => answerUpload(body as FormData)],
  [
    "get",
    /^\/mail\/messages\/([^/]+)\/attachments\/([^/]+)$/,
    ({ ids }) =>
      withMail(ids[0], () => new Blob([fileContents.get(ids[1] ?? "") ?? `content of ${ids[1]}`])),
  ],
  ["post", /^\/mail\/drafts$/, ({ body }) => answerDraft(body as WrittenMail)],
  [
    "post",
    /^\/mail\/undo$/,
    ({ body }) =>
      undoChange((body as { undoToken: string }).undoToken)
        ? null
        : new Refusal(404, "MAIL_NOT_002"),
  ],
];
