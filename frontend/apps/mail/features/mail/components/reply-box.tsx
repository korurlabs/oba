"use client";

import { Paperclip, X } from "lucide-react";
import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";
import { Textarea } from "@oba/ui/sky/field";
import { ToggleGroup, ToggleGroupItem } from "@oba/ui/sky/toggle-group";
import { useReplyToMail } from "../hooks/use-mail-changes";
import { useUnsentReply } from "../hooks/use-unsent";
import { ReplyVersionSchema, type Mail } from "../schemas";

export type ReplyBoxProps = {
  mail: Mail;
  onSent: () => void;
};

/**
 * The reply to the open mail. When AI prepared one it is already filled in,
 * marked as such, and can be swapped for a shorter or a Turkish one; from the
 * first change on it is the user's own text. The file that goes with the reply
 * is the one shown below it. Nothing is sent without a press on Send.
 */
export function ReplyBox({ mail, onSent }: ReplyBoxProps) {
  const t = useTranslations("mail.response");
  const [{ version, text, hasAttachment }, change] = useUnsentReply(mail.id);
  const { mutate, isPending } = useReplyToMail();
  const prepared = mail.preparedReply;
  const isPrepared = prepared !== null && text === undefined;
  const attachment = hasAttachment ? prepared?.attachment : null;
  const reply = text ?? prepared?.texts[version] ?? "";
  const canSend = reply.trim() !== "" && !isPending;

  return (
    <form
      aria-label={t("title")}
      onSubmit={(event) => {
        event.preventDefault();
        if (canSend) mutate({ mailId: mail.id, text: reply, hasAttachment }, { onSuccess: onSent });
      }}
      className="focus-within:border-ring mx-4 mb-4 shrink-0 overflow-hidden rounded-[18px] border"
    >
      <div className="bg-secondary flex min-h-11 flex-wrap items-center gap-1 border-b py-1 pr-2 pl-4">
        <p className="min-w-40 flex-1 text-[13.5px]">
          <span className="font-medium">{t("replyTo", { name: mail.contact.name })}</span>
          {isPrepared && <span className="text-muted-foreground">, {t("prepared")}</span>}
        </p>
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
              // Going back from own text to the prepared reply brings its file back too.
              change({
                version: chosen.data,
                text: undefined,
                hasAttachment: hasAttachment || !isPrepared,
              });
            }}
          >
            {ReplyVersionSchema.options.map((option) => (
              <ToggleGroupItem
                key={option}
                value={option}
                size="sm"
                className="text-muted-foreground data-[state=on]:bg-card data-[state=on]:text-foreground rounded-[10px] text-[13px]"
              >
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
        rows={prepared ? 4 : 2}
        className="placeholder:text-muted-foreground block min-h-0 resize-none rounded-none border-0 bg-transparent px-4 pt-3 pb-0 text-[15.5px] leading-[1.55] shadow-none focus-visible:ring-0 focus-visible:ring-offset-0"
      />
      <div className="flex flex-wrap items-center gap-2 pt-0.5 pr-2.5 pb-2.5 pl-4">
        <p className="flex min-w-0 flex-1 items-center gap-2 text-[13.5px]">
          {attachment && (
            <>
              <Paperclip aria-hidden className="text-muted-foreground size-4 shrink-0" />
              <span className="truncate">{attachment}</span>
              <Button
                type="button"
                variant="ghost"
                size="icon"
                aria-label={t("removeAttachment", { name: attachment })}
                onClick={() => change({ hasAttachment: false })}
                className="size-7 shrink-0"
              >
                <X aria-hidden />
              </Button>
            </>
          )}
        </p>
        <Button
          type="button"
          variant="ghost"
          size="lg"
          onClick={() => change({ text: "", hasAttachment: false })}
        >
          {t("clear")}
        </Button>
        <Button type="submit" size="lg" disabled={!canSend} className="font-semibold">
          {t("send")}
        </Button>
      </div>
    </form>
  );
}
