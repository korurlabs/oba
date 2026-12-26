"use client";

import type { ComponentType } from "react";
import { Archive, ArrowLeft, Clock, Forward, Inbox, Trash2 } from "lucide-react";
import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";
import { HEAD_BUTTON } from "@/lib/buttons";
import { useDeleteMail, useMoveMail } from "../hooks/use-mail-changes";
import { MailFolder, type Mail } from "../schemas";

type Action = { label: string; icon: ComponentType<{ className?: string }>; run: () => void };

/**
 * What can be done with the open mail. A mail outside the inbox can go back
 * there, except a sent one, which was never in it. Delete only moves it to the
 * bin of its mailbox, and nothing deletes it for good there. From the bin every
 * mail can go to the inbox, because the mail server empties it by itself.
 */
export function MailToolbar({
  mail,
  onForward,
  onClose,
}: {
  mail: Mail;
  onForward: () => void;
  onClose: () => void;
}) {
  const t = useTranslations("mail.actions");
  const move = useMoveMail();
  const remove = useDeleteMail();
  const inInbox = mail.folder === MailFolder.inbox;
  const inBin = mail.folder === MailFolder.trash;

  // The mail leaves the list, so the next one opens in its place.
  const moveTo = (folder: "inbox" | "later" | "archive") => () =>
    move.mutate({ mailId: mail.id, folder }, { onSuccess: onClose });

  const toBin: Action = {
    label: t("delete"),
    icon: Trash2,
    run: () => remove.mutate(mail.id, { onSuccess: onClose }),
  };

  const actions: Action[] = [];
  if (inInbox) {
    actions.push({ label: t("archive"), icon: Archive, run: moveTo("archive") }, toBin);
    actions.push({ label: t("later"), icon: Clock, run: moveTo("later") });
  } else if (inBin || !mail.isOutgoing) {
    actions.push({ label: t("toInbox"), icon: Inbox, run: moveTo("inbox") });
  }
  if (!inInbox && !inBin) actions.push(toBin);
  actions.push({ label: t("forward"), icon: Forward, run: onForward });

  return (
    <div
      role="group"
      aria-label={t("label")}
      className="flex min-h-[52px] shrink-0 flex-wrap items-center gap-0.5 border-b px-4 py-1"
    >
      <Button variant="ghost" onClick={onClose} className="lg:hidden">
        <ArrowLeft aria-hidden />
        {t("back")}
      </Button>
      {actions.map(({ label, icon: Icon, run }) => (
        <Button
          key={label}
          variant="ghost"
          onClick={run}
          disabled={move.isPending || remove.isPending || (move.mustWait && run !== onForward)}
          className={HEAD_BUTTON}
        >
          <Icon className="text-muted-foreground" />
          {label}
        </Button>
      ))}
    </div>
  );
}
