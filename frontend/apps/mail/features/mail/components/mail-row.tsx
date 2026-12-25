"use client";

import { useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import { cn } from "@/lib/utils";
import { contactLabel } from "../lib/contact";
import { MailFolder, type MailSummary } from "../schemas";
import { MailAvatar } from "./mail-avatar";

export type MailRowProps = {
  mail: MailSummary;
  isSelected: boolean;
  onSelect: (mailId: string) => void;
};

/**
 * One mail of a list: who, what about, and in one line what it wants. After
 * an answer that line says how the user answered.
 */
export function MailRow({ mail, isSelected, onSelect }: MailRowProps) {
  const t = useTranslations("mail");
  const { dayKey, relativeDay, formatDate, formatTime } = useDateFormat();
  const day = relativeDay(dayKey(mail.date));
  const time =
    day === "today"
      ? formatTime(mail.date)
      : day === "yesterday"
        ? t("yesterday")
        : formatDate(mail.date, "monthDay");
  // A draft can still be without a recipient.
  const name = contactLabel(mail.contact) || t("noRecipient");

  return (
    <button
      type="button"
      aria-current={isSelected ? "true" : undefined}
      onClick={() => onSelect(mail.id)}
      className={cn(
        "flex w-full gap-3 rounded-[12px] px-3 py-[7px] text-left leading-[1.3]",
        isSelected ? "bg-selected" : "hover:bg-accent"
      )}
    >
      <MailAvatar name={mail.contact.name} isDangerous={mail.folder === MailFolder.blocked} />
      <span className="flex min-w-0 flex-1 flex-col gap-px">
        <span className="flex items-center gap-2">
          <span
            className={cn(
              "min-w-0 flex-1 truncate text-[14px]",
              mail.isUnread || isSelected ? "font-semibold" : "font-medium"
            )}
          >
            {mail.isOutgoing && mail.contact.name ? t("to", { name }) : name}
          </span>
          {mail.isUnread && (
            <span className="bg-primary size-2 rounded-full">
              <span className="sr-only">{t("unread")}</span>
            </span>
          )}
          <time dateTime={mail.date} className="text-muted-foreground text-[12.5px]">
            {time}
          </time>
        </span>
        <span
          className={cn(
            "text-soft-foreground truncate text-[13.5px]",
            mail.isUnread && "font-medium"
          )}
        >
          {mail.subject || t("noSubject")}
        </span>
        <span
          className={cn(
            "truncate text-[13px]",
            mail.answer ? "text-success" : "text-muted-foreground"
          )}
        >
          {mail.answer ? t(`answers.${mail.answer}`) : mail.preview}
        </span>
      </span>
    </button>
  );
}
