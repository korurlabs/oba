"use client";

import { useLocale, useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";
import { Textarea } from "@oba/ui/sky/field";
import { ToggleGroup, ToggleGroupItem } from "@oba/ui/sky/toggle-group";
import { MAIN_BUTTON, SIDE_BUTTON } from "@/lib/buttons";
import { cn } from "@/lib/utils";
import { useReplyToMail } from "../hooks/use-mail-changes";
import { useUnsentReply } from "../hooks/use-unsent";
import { useUploads } from "../hooks/use-uploads";
import { replyPeopleOf } from "../lib/recipients";
import { LONGEST, ReplyVersionSchema, type Mail, type MailContact } from "../schemas";
import { AttachButton, AttachedFiles, LostFiles } from "./attached-files";

/** One option of a choice in the head of the box: quiet, and on the card when chosen. */
const CHOICE =
  "text-muted-foreground data-[state=on]:bg-card data-[state=on]:text-foreground rounded-[10px] text-[13px]";

/**
 * The reply addresses a sender named in place of their own. The user cannot
 * correct them in the reply box, so a refusal of an invalid address names them.
 */
function ownReplyAddressesOf(mail: Mail): string[] {
  const sender = mail.contact.address.toLowerCase();
  const replyTo = mail.replyTo ?? [];
  const isElsewhere = replyTo.some(({ address }) => address.toLowerCase() !== sender);
  return !mail.isOutgoing && isElsewhere ? replyTo.map(({ address }) => address) : [];
}

export type ReplyBoxProps = {
  mail: Mail;
  onSent: () => void;
};

/**
 * The reply to the open mail. When AI prepared one it is already filled in,
 * marked as such, and can be swapped for a shorter or a Turkish one; from the
 * first change on it is the user's own text. Nothing is sent without a press on
 * Send. "Reply to all" is offered only when it reaches more people than the
 * plain reply, and the head of the box names everybody who gets the answer.
 */
export function ReplyBox({ mail, onSent }: ReplyBoxProps) {
  const t = useTranslations("mail.response");
  const locale = useLocale();
  const [{ version, text, attachments, lostFiles, replyAll }, change] = useUnsentReply(mail.id);
  const { mutate, isPending, mustWait } = useReplyToMail(mail.id, ownReplyAddressesOf(mail));
  const prepared = mail.preparedReply;
  const isPrepared = prepared !== null && text === undefined;
  const reply = text ?? prepared?.texts[version] ?? "";
  const { uploads, isUploading, pick, retry, drop } = useUploads(
    attachments,
    (file) => change((now) => ({ attachments: [...now.attachments, file] })),
    (changed) => change((now) => ({ lostFiles: changed(now.lostFiles) }))
  );
  // Clearing takes away what stands there; a file on its way still arrives.
  const clear = () =>
    change((now) => ({
      text: "",
      attachments: [],
      lostFiles: now.lostFiles.filter(({ id }) => uploads.some((upload) => upload.id === id)),
    }));
  const canSend = reply.trim() !== "" && !isPending && !mustWait && !isUploading;
  const { replyTo, all } = replyPeopleOf(mail);
  const isAll = replyAll === true && all !== null;
  // A reply address the sender named in place of their own is shown, so the user sees where it goes.
  const isElsewhere = ({ address }: MailContact) =>
    !mail.isOutgoing &&
    address.toLowerCase() !== mail.contact.address.toLowerCase() &&
    replyTo.some((contact) => contact.address === address);
  const names = new Intl.ListFormat(locale, { type: "conjunction" }).format(
    (isAll ? all : replyTo).map((contact) =>
      isElsewhere(contact) ? `${contact.name} (${contact.address})` : contact.name
    )
  );

  return (
    <form
      aria-label={t("title")}
      onSubmit={(event) => {
        event.preventDefault();
        if (canSend) mutate({ text: reply, attachments, replyAll: isAll }, { onSuccess: onSent });
      }}
      className="focus-within:border-ring mx-4 mb-4 shrink-0 overflow-hidden rounded-[18px] border"
    >
      <fieldset disabled={isPending} className="contents">
        <div className="bg-secondary flex min-h-11 flex-wrap items-center gap-1 border-b py-1 pr-2 pl-[18px]">
          <p className="min-w-40 flex-1 text-[13.5px]">
            <span className="font-medium break-words">{t("replyTo", { name: names })}</span>
            {isPrepared && <span className="text-muted-foreground">, {t("prepared")}</span>}
          </p>
          {all && (
            <ToggleGroup
              type="single"
              spacing={1}
              aria-label={t("choice")}
              value={isAll ? "all" : "reply"}
              onValueChange={(next) => {
                if (next) change({ replyAll: next === "all" });
              }}
            >
              {(["reply", "all"] as const).map((option) => (
                <ToggleGroupItem key={option} value={option} size="sm" className={CHOICE}>
                  {t(option === "all" ? "replyAll" : "reply")}
                </ToggleGroupItem>
              ))}
            </ToggleGroup>
          )}
          {prepared && (
            <ToggleGroup
              type="single"
              spacing={1}
              aria-label={t("versions.label")}
              value={isPrepared ? version : ""}
              // Pressing the chosen version again reports "", which keeps it.
              onValueChange={(next) => {
                const chosen = ReplyVersionSchema.safeParse(next);
                if (!chosen.success) return;
                change({ version: chosen.data, text: undefined });
              }}
            >
              {ReplyVersionSchema.options.map((option) => (
                <ToggleGroupItem key={option} value={option} size="sm" className={CHOICE}>
                  {t(`versions.${option}`)}
                </ToggleGroupItem>
              ))}
            </ToggleGroup>
          )}
        </div>
        <Textarea
          value={reply}
          onChange={(event) => change({ text: event.target.value })}
          aria-label={t("title")}
          placeholder={t("placeholder")}
          maxLength={LONGEST.text}
          rows={prepared ? 4 : 2}
          className="placeholder:text-muted-foreground block min-h-0 resize-none rounded-none border-0 bg-transparent px-[18px] pt-3 pb-0 text-[15.5px] leading-[1.55] shadow-none focus-visible:ring-0 focus-visible:ring-offset-0"
        />
        <AttachedFiles
          files={attachments}
          uploads={uploads}
          onRetry={retry}
          onDrop={drop}
          onRemove={(fileId) =>
            change((now) => ({ attachments: now.attachments.filter(({ id }) => id !== fileId) }))
          }
          className="px-[18px]"
        />
        <LostFiles
          files={lostFiles}
          attached={[...attachments, ...uploads]}
          className="px-[18px]"
        />
        <div className="flex flex-wrap items-center justify-end gap-2 pt-0.5 pr-2.5 pb-2.5 pl-1.5">
          <div className="mr-auto">
            <AttachButton onPick={pick} disabled={isPending} />
          </div>
          <Button
            type="button"
            variant="ghost"
            size="lg"
            onClick={clear}
            className={cn(SIDE_BUTTON, "text-soft-foreground px-3.5")}
          >
            {t("clear")}
          </Button>
          <Button type="submit" size="lg" disabled={!canSend} className={MAIN_BUTTON}>
            {t("send")}
          </Button>
        </div>
      </fieldset>
    </form>
  );
}
