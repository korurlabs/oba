"use client";

import { Check } from "lucide-react";
import { useTranslations } from "next-intl";
import { MailFolder, type Mail } from "../schemas";
import { InvitationBar } from "./invitation-bar";
import { ReplyBox } from "./reply-box";

export type MailResponseProps = {
  mail: Mail;
  onAnswered: () => void;
};

/**
 * What the user can answer below the open mail: an invitation, a reply, or
 * the answer already given. Mail outside the inbox and mail a system sent
 * take no answer.
 */
export function MailResponse({ mail, onAnswered }: MailResponseProps) {
  const t = useTranslations("mail.answers");

  if (mail.answer) {
    return (
      <p className="bg-success-light text-success mx-4 mb-4 flex shrink-0 items-center gap-2 rounded-2xl px-4 py-3.5 text-sm">
        <Check aria-hidden className="size-4" />
        {t(mail.answer)}
      </p>
    );
  }
  if (mail.folder !== MailFolder.inbox || mail.isAutomatic || mail.isOutgoing) return null;
  // An invitation is answered in the calendar of the user, which a shared mailbox has no part in.
  if (mail.invitation && !mail.mailbox) {
    return <InvitationBar mailId={mail.id} invitation={mail.invitation} onAnswered={onAnswered} />;
  }
  return <ReplyBox mail={mail} onSent={onAnswered} />;
}
