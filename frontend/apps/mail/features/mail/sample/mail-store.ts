import { MailFolder, SharedMailboxSchema, type Mail, type MailView } from "../schemas";
import { SAMPLE_MAILS } from "./sample-mails";

/**
 * The sample mail as this browser tab holds it. Only the browser changes it,
 * so a reload starts from the sample again and no visitor sees the changes of
 * another.
 */
const mails: readonly Mail[] = SAMPLE_MAILS;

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
