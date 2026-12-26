"use client";

import { ArrowLeft, ShieldX } from "lucide-react";
import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";
import { MAIN_BUTTON, SIDE_BUTTON } from "@/lib/buttons";
import { cn } from "@/lib/utils";
import { useDeleteMail, useMoveMail } from "../hooks/use-mail-changes";
import { MailFolder, type Lookalike, type Mail } from "../schemas";

export type BlockedMailProps = {
  mail: Mail;
  onClose: () => void;
};

/**
 * Why a dangerous mail was kept out of the inbox. It shows the evidence, or
 * without any the sender and the plain text, and never the mail as it was
 * made, so nothing in it can be opened by accident. Deleting is the main
 * action; letting it through is the exception. From the bin it only goes back
 * to the blocked mail, so it is never one press away from the inbox there.
 */
export function BlockedMail({ mail, onClose }: BlockedMailProps) {
  const t = useTranslations("mail.blocked");
  const { id: mailId, block } = mail;
  const move = useMoveMail();
  const remove = useDeleteMail();
  const isBusy = move.isPending || remove.isPending || move.mustWait;

  return (
    <>
      <article className="min-h-0 flex-1 overflow-auto px-5 py-7 sm:px-7">
        <Button variant="ghost" onClick={onClose} className="mb-3 -ml-3 lg:hidden">
          <ArrowLeft aria-hidden />
          {t("back")}
        </Button>
        <p className="text-error flex items-center gap-2 text-[13.5px] font-medium">
          <ShieldX aria-hidden className="size-[17px]" />
          {t("notice")}
        </p>
        {block ? <Evidence block={block} /> : <PlainMail mail={mail} />}
      </article>
      <div className="bg-secondary mx-4 mb-4 flex shrink-0 flex-wrap items-center justify-end gap-2 rounded-[18px] py-3.5 pr-3.5 pl-5">
        <p className="text-muted-foreground min-w-48 flex-1 text-[13.5px]">{t("deletedLater")}</p>
        {mail.folder === MailFolder.trash ? (
          <Button
            size="lg"
            disabled={isBusy}
            onClick={() => move.mutate({ mailId, folder: "blocked" }, { onSuccess: onClose })}
            className={MAIN_BUTTON}
          >
            {t("toBlocked")}
          </Button>
        ) : (
          <>
            <Button
              variant="ghost"
              size="lg"
              disabled={isBusy}
              onClick={() => move.mutate({ mailId, folder: "inbox" }, { onSuccess: onClose })}
              className={cn(SIDE_BUTTON, "bg-card")}
            >
              {t("release")}
            </Button>
            <Button
              size="lg"
              disabled={isBusy}
              onClick={() => remove.mutate(mailId, { onSuccess: onClose })}
              className={MAIN_BUTTON}
            >
              {t("delete")}
            </Button>
          </>
        )}
      </div>
    </>
  );
}

/** What gave the mail away. */
function Evidence({ block }: { block: NonNullable<Mail["block"]> }) {
  const t = useTranslations("mail.blocked");
  return (
    <>
      <h2 className="mt-2.5 text-2xl leading-[1.35]">{block.title}</h2>
      <p className="text-soft-foreground mt-2 max-w-[620px] text-[14.5px] leading-[1.6]">
        {block.text}
      </p>
      <dl className="bg-secondary mt-[22px] rounded-[18px] px-[22px] py-4">
        <LookalikeRow lookalike={block.trusted} markClassName="bg-success-light text-success" />
        <LookalikeRow lookalike={block.received} markClassName="bg-error-light text-error" />
      </dl>
      <h3 className="mt-[26px] mb-1 text-[15px]">{t("reasons")}</h3>
      <ul>
        {block.reasons.map((reason) => (
          <li
            key={reason}
            className="border-separator text-soft-foreground border-b border-dashed py-3 text-sm leading-normal"
          >
            {reason}
          </li>
        ))}
      </ul>
    </>
  );
}

/** Who sent it and what it says, as text without a link or a picture. */
function PlainMail({ mail: { subject, contact, text, isCut } }: { mail: Mail }) {
  const t = useTranslations("mail");
  return (
    <>
      <h2 className="mt-2.5 text-2xl leading-[1.35] break-words">{subject || t("noSubject")}</h2>
      <p className="text-muted-foreground mt-2 text-[13.5px] break-all">
        {contact.name === contact.address ? contact.name : `${contact.name}, ${contact.address}`}
      </p>
      <p className="bg-secondary mt-5 max-w-[670px] rounded-[18px] px-5 py-3 text-[15px] leading-[1.6] break-words whitespace-pre-line">
        {text}
      </p>
      {/* The user judges from this text whether to let the mail in, so a cut one must say so. */}
      {isCut && <p className="text-muted-foreground mt-3 text-sm">{t("isCut")}</p>}
    </>
  );
}

/**
 * One of the two names to compare, large and in letters of equal width, so
 * both line up and the marked part stands out. A screen reader hears the name
 * as one word.
 */
function LookalikeRow({
  lookalike: { label, start, different, end },
  markClassName,
}: {
  lookalike: Lookalike;
  markClassName: string;
}) {
  return (
    <div className="flex min-h-[50px] flex-wrap items-center">
      <dt className="text-muted-foreground w-40 shrink-0 text-[13.5px]">{label}</dt>
      <dd className="font-mono text-[22px] break-all sm:text-[26px]">
        <span className="sr-only">{`${start}${different}${end}`}</span>
        <span aria-hidden>
          {start}
          <mark className={cn("rounded-[7px]", markClassName)}>{different}</mark>
          {end}
        </span>
      </dd>
    </div>
  );
}
