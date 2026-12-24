import {
  MailFolder,
  SharedMailboxSchema,
  type Mail,
  type MailContact,
  type MailView,
} from "../schemas";
import { SAMPLE_MAILS } from "./sample-mails";

/**
 * The sample mail as this browser tab holds it. Only the browser changes it,
 * so a reload starts from the sample again and no visitor sees the changes of
 * another.
 */
let mails: readonly Mail[] = SAMPLE_MAILS;

/** What a changed mail was before; undefined for a mail the change added. */
type Before = { id: string; mail: Mail | undefined };

/** The changes of this tab that can still be undone, by the token their answer carried. */
const undoable = new Map<string, Before[]>();
let changeCount = 0;
let newMailCount = 0;

function isInView(mail: Mail, view: MailView): boolean {
  const shared = SharedMailboxSchema.safeParse(view);
  if (shared.success) return mail.folder === MailFolder.inbox && mail.mailbox === shared.data;
  return mail.folder === view;
}

function matches(mail: Mail, search: string): boolean {
  const { name, organization, address } = mail.contact;
  const words = [name, organization ?? "", address, mail.subject, mail.preview, mail.text];
  return words.join(" ").toLowerCase().includes(search.trim().toLowerCase());
}

/** The mail of a view that holds the searched text, newest first. */
export function findMails(view: MailView, search: string): Mail[] {
  return mails
    .filter((mail) => isInView(mail, view) && matches(mail, search))
    .sort((a, b) => Date.parse(b.date) - Date.parse(a.date));
}

export function findMail(mailId: string): Mail | undefined {
  return mails.find((mail) => mail.id === mailId);
}

/**
 * Adds or replaces mail and drops the removed ones, as one change. Returns
 * the token that undoes it.
 */
export function changeMails(changed: readonly Mail[], removedIds: readonly string[] = []): string {
  const ids = [...changed.map((mail) => mail.id), ...removedIds];
  changeCount += 1;
  const token = `change-${changeCount}`;
  undoable.set(
    token,
    ids.map((id) => ({ id, mail: findMail(id) }))
  );
  mails = [...changed, ...mails.filter((mail) => !ids.includes(mail.id))];
  return token;
}

/** Everything known about an address from earlier mail. */
export function findContact(address: string): MailContact | undefined {
  return mails.find((mail) => mail.contact.address === address)?.contact;
}

/** An id no other mail of this tab has. */
export function newMailId(): string {
  newMailCount += 1;
  return `new-mail-${newMailCount}`;
}

/** Puts back only the mail one change touched, so later changes to other mail stay. */
export function undoChange(token: string): boolean {
  const before = undoable.get(token);
  if (!before) return false;
  undoable.delete(token);
  const ids = before.map(({ id }) => id);
  mails = [
    ...before.flatMap(({ mail }) => mail ?? []),
    ...mails.filter((mail) => !ids.includes(mail.id)),
  ];
  return true;
}

/** Starts from the sample again, for a test. */
export function resetMails(): void {
  mails = SAMPLE_MAILS;
  undoable.clear();
}
