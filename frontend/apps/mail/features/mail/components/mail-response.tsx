"use client";

import { Check } from "lucide-react";
import { useTranslations } from "next-intl";
import { MailFolder, type Mail } from "../schemas";
import { InvitationBar } from "./invitation-bar";
import { ReplyBox } from "./reply-box";

export type MailResponseProps = {
  mail: Mail;
  /** What the user typed for this mail; undefined while the prepared draft stands. */
  replyText: string | undefined;
  onReplyTextChange: (text: string | undefined) => void;
  onAnswered: () => void;
};

/**
 * What the user can answer below the open mail: an invitation, a reply, or
 * the answer already given. Mail outside the inbox and mail a system sent
 * take no answer.
 */
export function MailResponse({
  mail,
  replyText,
  onReplyTextChange,
  onAnswered,
}: MailResponseProps) {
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
  if (mail.invitation) {
    return <InvitationBar mailId={mail.id} invitation={mail.invitation} onAnswered={onAnswered} />;
  }
  return (
    <ReplyBox mail={mail} text={replyText} onTextChange={onReplyTextChange} onSent={onAnswered} />
  );
}
