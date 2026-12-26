"use client";

import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useTranslations } from "next-intl";
import { FormProvider, useForm, type ControllerRenderProps } from "react-hook-form";
import { toast } from "sonner";
import { Button } from "@oba/ui/sky/button";
import { Input, NativeSelect, Textarea } from "@oba/ui/sky/field";
import { FormControl, FormField, FormItem, FormLabel, FormMessage } from "@oba/ui/components/form";
import { HEAD_BUTTON, MAIN_BUTTON, SIDE_BUTTON } from "@/lib/buttons";
import { cn } from "@/lib/utils";
import { dropDraftUndo, useDeleteMail, useSaveDraft, useSendMail } from "../hooks/use-mail-changes";
import { useSharedMailboxes } from "../hooks/use-mails";
import { useUnsentMail } from "../hooks/use-unsent";
import { useUploads } from "../hooks/use-uploads";
import { addAddresses } from "../lib/recipients";
import {
  composeFormSchema,
  LONGEST,
  MailSenderSchema,
  type ComposeValues,
  type Attachment,
} from "../schemas";
import { AttachButton, AttachedFiles, LostFiles } from "./attached-files";
import { RecipientField } from "./recipient-field";

const FIELD =
  "placeholder:text-muted-foreground h-12 flex-1 rounded-none border-0 bg-transparent px-0 shadow-none focus-visible:ring-0 focus-visible:ring-offset-0";

/** A field has no border of its own, so the row it stands in shows that it has the focus. */
const FOCUSED_ROW = "focus-within:border-ring focus-within:shadow-[inset_0_-1px_0_var(--ring)]";

export type ComposeFormProps = {
  /** What the user's text is kept under until it is sent or saved: the mail it is about, or "new". */
  unsentId: string;
  /** The mail before the user writes: empty, a draft, or the quoted text of a forwarded mail. */
  initial: ComposeValues;
  /** The draft being continued; null for a mail that is not saved yet. */
  draftId: string | null;
  /** Names of files the original mail has and this one cannot take along. */
  leftOut: string[];
  /** The text holds only the first part of the mail it comes from, so saving or sending drops the rest. */
  isCut: boolean;
  /** The mail was sent, saved, deleted or left as it was, so the form can go. */
  onClose: () => void;
  onReopen: () => void;
};

/**
 * Writes one mail. Sending needs a recipient, saving a draft needs nothing.
 * Closing a form with changes saves them as a draft, or keeps them in this tab
 * while that is not possible, so no text is lost without the user asking for it.
 */
export function ComposeForm({
  unsentId,
  initial,
  draftId,
  leftOut,
  isCut,
  onClose,
  onReopen,
}: ComposeFormProps) {
  const t = useTranslations("mail.compose");
  const formId = useId();
  const { textKey, doneCount, unsent, setUnsent, putBack } = useUnsentMail(unsentId);
  // Files the original mail or the draft has are on the server, so they are not lost.
  const { lostFiles: lostBefore, ...written } = unsent ?? { ...initial, lostFiles: [] };
  const isOwn = ({ id }: Attachment) => initial.attachments.some((file) => file.id === id);
  const ownFiles = lostBefore.filter(isOwn);
  const [lostFiles, setLostFiles] = useState(lostBefore.filter((file) => !isOwn(file)));
  const latestLost = useRef(lostFiles);
  const form = useForm<ComposeValues>({
    resolver: zodResolver(composeFormSchema(t)),
    defaultValues: { ...written, attachments: [...ownFiles, ...written.attachments] },
  });
  const forget = () => setUnsent(undefined);
  const send = useSendMail(textKey, forget);
  const save = useSaveDraft(textKey, forget, ({ from, to, cc, subject, text, attachments }) => {
    putBack({ from, to, cc, subject, text, attachments });
    onReopen();
  });
  const remove = useDeleteMail(textKey);
  // A mailbox the user left stays readable as the sender of an older draft.
  const senders = new Set([initial.from, "own" as const, ...useSharedMailboxes()]);
  const { watch, getValues, setValue } = form;
  const attachments = watch("attachments");
  const [typed, setTyped] = useState({ to: "", cc: "" });
  const latestTyped = useRef(typed);
  const changeTyped = (change: (now: typeof typed) => typeof typed) => {
    latestTyped.current = change(latestTyped.current);
    setTyped(latestTyped.current);
  };
  const [isCcOpen, setCcOpen] = useState(initial.cc.length > 0 || written.cc.length > 0);
  /** What is typed in an address row counts as written before the mail is sent, saved or closed. */
  const addTyped = (): ComposeValues => {
    for (const name of ["to", "cc"] as const) {
      const text = latestTyped.current[name];
      if (text.trim()) setValue(name, addAddresses(getValues(name), text));
    }
    changeTyped(() => ({ to: "", cc: "" }));
    return getValues();
  };
  const { uploads, isUploading, pick, retry, drop } = useUploads(
    attachments,
    (file) => setValue("attachments", [...getValues("attachments"), file]),
    (change) => {
      latestLost.current = change(latestLost.current);
      setLostFiles(latestLost.current);
      setUnsent({ ...getValues(), lostFiles: latestLost.current });
      dropDraftUndo();
    }
  );
  const isOnItsWay = send.isPending || save.isPending || remove.isPending;
  const isBusy = isOnItsWay || isUploading || send.mustWait;

  // The form that started the change may be gone, so any open form with this text closes.
  const doneBefore = useRef(doneCount);
  useEffect(() => {
    if (doneCount === doneBefore.current) return;
    doneBefore.current = doneCount;
    onClose();
  }, [doneCount, onClose]);

  // A form that goes without a blur, such as on the browser's Back button, keeps a half-typed address.
  const keepTyped = useRef(() => undefined as void);
  useEffect(() => {
    keepTyped.current = () => {
      const { to, cc } = latestTyped.current;
      if (!to.trim() && !cc.trim()) return;
      const values = getValues();
      setUnsent({
        ...values,
        to: addAddresses(values.to, to),
        cc: addAddresses(values.cc, cc),
        lostFiles: latestLost.current,
      });
    };
  });
  useEffect(() => () => keepTyped.current(), []);

  useEffect(() => {
    const subscription = watch(() => {
      setUnsent({ ...getValues(), lostFiles: latestLost.current });
      dropDraftUndo();
    });
    return () => subscription.unsubscribe();
  }, [watch, getValues, setUnsent]);

  const saveAndClose = () => save.mutate({ ...addTyped(), draftId });
  const close = () => {
    // Sending, saving and deleting go on without the form, and each says how it went.
    if (isOnItsWay) return onClose();
    const values = addTyped();
    const names = ["from", "to", "cc", "subject", "text"] as const;
    const fileIds = ({ attachments }: ComposeValues) => attachments.map(({ id }) => id).join();
    const isChanged =
      names.some((name) => JSON.stringify(values[name]) !== JSON.stringify(initial[name])) ||
      fileIds(values) !== fileIds(initial);
    if (isUploading || (isChanged && send.mustWait)) {
      // It cannot be saved now, and the user must not have to wait to get out.
      toast.info(t("kept"));
      return onClose();
    }
    if (isChanged) return saveAndClose();
    forget();
    onClose();
  };

  return (
    <FormProvider {...form}>
      <div className="flex h-16 shrink-0 items-center gap-2 pr-4 pl-5 sm:pl-7">
        <h2 className="min-w-0 flex-1 truncate text-xl">{draftId ? t("draft") : t("new")}</h2>
        {draftId && (
          <Button
            variant="ghost"
            className={HEAD_BUTTON}
            disabled={isBusy}
            onClick={() => {
              dropDraftUndo();
              remove.mutate(draftId);
            }}
          >
            {t("delete")}
          </Button>
        )}
        <Button variant="ghost" onClick={close} className={HEAD_BUTTON}>
          {t("close")}
        </Button>
      </div>
      <form
        id={formId}
        aria-label={t("new")}
        noValidate
        onSubmit={(event) => {
          addTyped();
          return form.handleSubmit((values) => {
            dropDraftUndo();
            send.mutate({ ...values, draftId });
          })(event);
        }}
        className="flex min-h-0 flex-1 flex-col"
      >
        {/* What is typed while the mail is on its way would be lost with it. */}
        <fieldset disabled={isOnItsWay} className="contents">
          {/* One label column for every row, as wide as the longest label of the language. */}
          <div className="grid grid-cols-[auto_minmax(0,1fr)] px-5 sm:px-7">
            <ComposeRow name="from" label={t("from")}>
              {(field) => (
                <NativeSelect {...field} className={cn(FIELD, "-ml-1 justify-self-start")}>
                  {MailSenderSchema.options
                    .filter((sender) => senders.has(sender))
                    .map((sender) => (
                      <option key={sender} value={sender} className="bg-popover">
                        {sender === "own" ? t("ownAddress") : sender}
                      </option>
                    ))}
                </NativeSelect>
              )}
            </ComposeRow>
            <ComposeRow name="to" label={t("to")}>
              {(field) => (
                <RecipientField
                  {...field}
                  name="to"
                  text={typed.to}
                  onTextChange={(to) => changeTyped((now) => ({ ...now, to }))}
                  placeholder={t("toPlaceholder")}
                  end={
                    !isCcOpen && (
                      <button
                        type="button"
                        aria-label={t("addCc")}
                        onClick={() => setCcOpen(true)}
                        className="text-soft-foreground hover:bg-secondary focus-visible:ring-ring ml-auto rounded-[10px] px-2.5 py-1.5 text-[13.5px] outline-none focus-visible:ring-2"
                      >
                        {t("cc")}
                      </button>
                    )
                  }
                />
              )}
            </ComposeRow>
            {isCcOpen && (
              <ComposeRow name="cc" label={t("cc")}>
                {(field) => (
                  <RecipientField
                    {...field}
                    name="cc"
                    text={typed.cc}
                    onTextChange={(cc) => changeTyped((now) => ({ ...now, cc }))}
                  />
                )}
              </ComposeRow>
            )}
            <ComposeRow name="subject" label={t("subject")}>
              {(field) => (
                <Input
                  {...field}
                  type="text"
                  maxLength={LONGEST.subject}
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
                maxLength={LONGEST.text}
                className="placeholder:text-muted-foreground focus-visible:border-ring mx-2 my-2 min-h-32 w-auto flex-1 resize-none rounded-[14px] border border-transparent bg-transparent px-3 py-2 text-base leading-[1.6] shadow-none focus-visible:ring-0 focus-visible:ring-offset-0 sm:mx-4"
              />
            )}
          />
          <AttachedFiles
            files={attachments}
            uploads={uploads}
            onRetry={retry}
            onDrop={drop}
            onRemove={(fileId) =>
              setValue(
                "attachments",
                getValues("attachments").filter(({ id }) => id !== fileId)
              )
            }
            className="mb-3 shrink-0 px-5 sm:px-7"
          />
          <LostFiles
            files={lostFiles}
            attached={[...attachments, ...uploads]}
            className="mb-3 px-5 sm:px-7"
          />
          {leftOut.length > 0 && (
            <p className="text-muted-foreground mb-3 px-5 text-[13.5px] sm:px-7">
              {t("leftOut", { files: leftOut.join(", ") })}
            </p>
          )}
          {isCut && (
            <p className="text-muted-foreground mb-3 px-5 text-[13.5px] sm:px-7">{t("isCut")}</p>
          )}
        </fieldset>
      </form>
      <div className="flex shrink-0 flex-wrap justify-end gap-2 px-4 pb-4">
        <div className="mr-auto">
          <AttachButton onPick={pick} disabled={isOnItsWay} />
        </div>
        <Button
          variant="secondary"
          size="lg"
          disabled={isBusy}
          onClick={saveAndClose}
          className={SIDE_BUTTON}
        >
          {t("save")}
        </Button>
        <Button type="submit" form={formId} size="lg" disabled={isBusy} className={MAIN_BUTTON}>
          {t("send")}
        </Button>
      </div>
    </FormProvider>
  );
}

type RowName = Exclude<keyof ComposeValues, "text" | "attachments">;

/** The label beside its field, which the shared form fields cannot do: they put it above a box. */
function ComposeRow<Name extends RowName>({
  name,
  label,
  children,
}: {
  name: Name;
  label: string;
  children: (field: ControllerRenderProps<ComposeValues, Name>) => ReactNode;
}) {
  return (
    <FormField<ComposeValues, Name>
      name={name}
      render={({ field }) => (
        <FormItem
          className={cn(
            "border-separator col-span-2 grid-cols-subgrid items-center gap-0 border-b border-dashed",
            FOCUSED_ROW
          )}
        >
          <FormLabel className="text-muted-foreground min-w-[76px] pr-3 text-sm font-normal">
            {label}
          </FormLabel>
          <FormControl>{children(field)}</FormControl>
          <FormMessage className="col-start-2 pb-2" />
        </FormItem>
      )}
    />
  );
}
