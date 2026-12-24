"use client";

import { useEffect, useId, useState, type ReactNode } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { Paperclip, Sparkles } from "lucide-react";
import { useTranslations } from "next-intl";
import { FormProvider, useForm, type ControllerRenderProps } from "react-hook-form";
import { Button } from "@oba/ui/sky/button";
import { Input, NativeSelect, Textarea } from "@oba/ui/sky/field";
import { FormControl, FormField, FormItem, FormLabel, FormMessage } from "@oba/ui/components/form";
import { cn } from "@/lib/utils";
import {
  dropDraftUndo,
  useDeleteMail,
  useSaveDraft,
  useSendMail,
  useWriteDraft,
} from "../hooks/use-mail-changes";
import { useUnsentMail } from "../hooks/use-unsent";
import { composeFormSchema, MailSenderSchema, type ComposeValues } from "../schemas";

const FIELD =
  "placeholder:text-muted-foreground h-11 flex-1 rounded-none border-0 bg-transparent px-0 shadow-none focus-visible:ring-0 focus-visible:ring-offset-0";

/** A field has no border of its own, so the row it stands in shows that it has the focus. */
const FOCUSED_ROW = "focus-within:border-ring focus-within:shadow-[inset_0_-1px_0_var(--ring)]";

export type ComposeFormProps = {
  /** What the user's text is kept under until it is sent or saved: the mail it is about, or "new". */
  unsentId: string;
  /** The mail before the user writes: empty, a draft, or the quoted text of a forwarded mail. */
  initial: ComposeValues;
  /** The draft being continued; null for a mail that is not saved yet. */
  draftId: string | null;
  /** The file that goes with the mail. */
  attachment: string | null;
  /** The mail was sent, saved, deleted or left as it was, so the form can go. */
  onClose: () => void;
  onReopen: () => void;
};

/**
 * Writes one mail. AI can write a first version from a few words; it fills
 * only what is still empty and keeps what the user already wrote. Sending
 * needs a recipient, saving a draft needs nothing. Closing a form with changes
 * saves them as a draft, so no text is lost without the user asking for it.
 */
export function ComposeForm({
  unsentId,
  initial,
  draftId,
  attachment,
  onClose,
  onReopen,
}: ComposeFormProps) {
  const t = useTranslations("mail.compose");
  const formId = useId();
  const [brief, setBrief] = useState("");
  const { unsent, setUnsent, putBack } = useUnsentMail(unsentId);
  const form = useForm<ComposeValues>({
    resolver: zodResolver(composeFormSchema(t)),
    defaultValues: unsent ?? initial,
  });
  const forget = () => setUnsent(undefined);
  const send = useSendMail(forget);
  const save = useSaveDraft(forget, ({ from, to, subject, text }) => {
    putBack({ from, to, subject, text });
    onReopen();
  });
  const remove = useDeleteMail();
  const write = useWriteDraft();
  const isBusy = send.isPending || save.isPending || remove.isPending;

  const { watch, getValues } = form;
  useEffect(() => {
    const subscription = watch(() => {
      setUnsent(getValues());
      dropDraftUndo();
    });
    return () => subscription.unsubscribe();
  }, [watch, getValues, setUnsent]);

  const saveAndClose = () =>
    save.mutate({ ...getValues(), draftId, attachment }, { onSuccess: onClose });
  const close = () => {
    const values = getValues();
    const names = ["from", "to", "subject", "text"] as const;
    if (names.some((name) => values[name] !== initial[name])) return saveAndClose();
    forget();
    onClose();
  };

  const writeDraft = () =>
    write.mutate(brief, {
      onSuccess: ({ data }) => {
        if (!data) return;
        const { to, subject, text } = form.getValues();
        form.setValue("to", to || data.to, { shouldValidate: form.getFieldState("to").invalid });
        form.setValue("subject", subject || data.subject);
        form.setValue("text", text.trim() ? `${data.text}\n\n${text.trimStart()}` : data.text);
      },
    });

  return (
    <FormProvider {...form}>
      <div className="flex h-16 shrink-0 items-center gap-2 pr-4 pl-5 sm:pl-7">
        <h2 className="min-w-0 flex-1 truncate text-xl">{draftId ? t("draft") : t("new")}</h2>
        {draftId && (
          <Button
            variant="ghost"
            disabled={isBusy}
            onClick={() => {
              dropDraftUndo();
              remove.mutate(draftId, { onSuccess: onClose });
            }}
          >
            {t("delete")}
          </Button>
        )}
        <Button variant="ghost" disabled={isBusy} onClick={close}>
          {t("close")}
        </Button>
      </div>
      <form
        id={formId}
        aria-label={t("new")}
        noValidate
        onSubmit={form.handleSubmit((values) => {
          dropDraftUndo();
          send.mutate({ ...values, draftId, attachment }, { onSuccess: onClose });
        })}
        className="flex min-h-0 flex-1 flex-col"
      >
        <div className="px-5 sm:px-7">
          <ComposeRow name="from" label={t("from")}>
            {(field) => (
              <NativeSelect {...field} className={FIELD}>
                {MailSenderSchema.options.map((sender) => (
                  <option key={sender} value={sender} className="bg-popover">
                    {sender === "own" ? t("ownAddress") : sender}
                  </option>
                ))}
              </NativeSelect>
            )}
          </ComposeRow>
          <ComposeRow name="to" label={t("to")}>
            {(field) => (
              <Input {...field} type="email" placeholder={t("toPlaceholder")} className={FIELD} />
            )}
          </ComposeRow>
          <ComposeRow name="subject" label={t("subject")}>
            {(field) => (
              <Input
                {...field}
                type="text"
                placeholder={t("subjectPlaceholder")}
                className={FIELD}
              />
            )}
          </ComposeRow>
        </div>
        {/* The shared text area field is a bordered box of fixed height; this text fills the pane. */}
        <FormField
          control={form.control}
          name="text"
          render={({ field }) => (
            <Textarea
              {...field}
              aria-label={t("text")}
              placeholder={t("textPlaceholder")}
              className="placeholder:text-muted-foreground focus-visible:border-ring mx-2 my-2 min-h-32 w-auto flex-1 resize-none rounded-[14px] border border-transparent bg-transparent px-3 py-2 text-base leading-[1.6] shadow-none focus-visible:ring-0 focus-visible:ring-offset-0 sm:mx-4"
            />
          )}
        />
        {attachment && (
          <p className="mb-3 flex items-center gap-2 px-5 text-[13.5px] sm:px-7">
            <Paperclip aria-hidden className="text-muted-foreground size-4 shrink-0" />
            <span className="truncate">{attachment}</span>
          </p>
        )}
      </form>
      <form
        aria-label={t("ai.label")}
        onSubmit={(event) => {
          event.preventDefault();
          if (brief.trim()) writeDraft();
        }}
        className="bg-summary focus-within:border-ring mx-4 mb-2.5 flex shrink-0 items-center gap-2.5 rounded-[18px] border border-transparent py-2.5 pr-2.5 pl-4"
      >
        <Sparkles aria-hidden className="text-link size-[17px] shrink-0" />
        <Input
          type="text"
          value={brief}
          onChange={(event) => setBrief(event.target.value)}
          aria-label={t("ai.label")}
          placeholder={t("ai.label")}
          className={FIELD}
        />
        <Button
          type="submit"
          variant="outline"
          disabled={!brief.trim() || write.isPending}
          className="bg-card"
        >
          {write.isPending ? t("ai.writing") : t("ai.write")}
        </Button>
      </form>
      <div className="flex shrink-0 justify-end gap-2 px-4 pb-4">
        <Button variant="secondary" size="lg" disabled={isBusy} onClick={saveAndClose}>
          {t("save")}
        </Button>
        <Button type="submit" form={formId} size="lg" disabled={isBusy} className="font-semibold">
          {t("send")}
        </Button>
      </div>
    </FormProvider>
  );
}

/** The label beside its field, which the shared form fields cannot do: they put it above a box. */
function ComposeRow({
  name,
  label,
  children,
}: {
  name: keyof ComposeValues;
  label: string;
  children: (field: ControllerRenderProps<ComposeValues>) => ReactNode;
}) {
  return (
    <FormField<ComposeValues>
      name={name}
      render={({ field }) => (
        <FormItem className={cn("gap-0 border-b", FOCUSED_ROW)}>
          <div className="flex items-center">
            <FormLabel className="text-muted-foreground w-20 shrink-0 text-sm font-normal">
              {label}
            </FormLabel>
            <FormControl>{children(field)}</FormControl>
          </div>
          <FormMessage className="pb-2 pl-20" />
        </FormItem>
      )}
    />
  );
}
