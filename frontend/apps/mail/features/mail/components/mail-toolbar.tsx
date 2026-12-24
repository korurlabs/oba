"use client";

import type { ComponentType } from "react";
import { Archive, ArrowLeft, Clock, Forward, Inbox, Ticket } from "lucide-react";
import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";
import { useCreateTicket, useMoveMail } from "../hooks/use-mail-changes";
import { MailFolder, type Mail } from "../schemas";

type Action = { label: string; icon: ComponentType<{ className?: string }>; run: () => void };

/**
 * What can be done with the open mail. A mail outside the inbox can go back
 * there, except a sent one, which was never in it. A ticket is offered once,
 * and only for mail a person wrote.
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
  const createTicket = useCreateTicket();
  const isBusy = move.isPending || createTicket.isPending;
  const inInbox = mail.folder === MailFolder.inbox;

  // The mail leaves the list, so the next one opens in its place.
  const moveTo = (folder: "inbox" | "later" | "archive") => () =>
    move.mutate({ mailId: mail.id, folder }, { onSuccess: onClose });

  const actions: Action[] = [];
  if (inInbox) {
    actions.push({ label: t("archive"), icon: Archive, run: moveTo("archive") });
    actions.push({ label: t("later"), icon: Clock, run: moveTo("later") });
  } else if (!mail.isOutgoing) {
    actions.push({ label: t("toInbox"), icon: Inbox, run: moveTo("inbox") });
  }
  actions.push({ label: t("forward"), icon: Forward, run: onForward });
  if (inInbox && !mail.isAutomatic && !mail.invitation && !mail.hasTicket) {
    actions.push({
      label: t("createTicket"),
      icon: Ticket,
      run: () => createTicket.mutate(mail.id),
    });
  }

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
        <Button key={label} variant="ghost" onClick={run} disabled={isBusy} className="font-normal">
          <Icon className="text-muted-foreground" />
          {label}
        </Button>
      ))}
    </div>
  );
}
