"use client";

import { useRef } from "react";
import { Paperclip, X } from "lucide-react";
import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";
import { cn } from "@/lib/utils";
import { MAX_MAIL_BYTES, type Attachment } from "../schemas";

/** Opens the browser's file dialog. The limit stands in its name, so it is known before a pick. */
export function AttachButton({
  onPick,
  disabled,
}: {
  onPick: (files: File[]) => void;
  disabled?: boolean;
}) {
  const t = useTranslations("mail.files");
  const input = useRef<HTMLInputElement>(null);
  return (
    <>
      <input
        ref={input}
        type="file"
        multiple
        hidden
        aria-label={t("attach")}
        onChange={({ target }) => {
          onPick([...(target.files ?? [])]);
          // Without this, picking the same file again after a failure reports no change.
          target.value = "";
        }}
      />
      <Button
        type="button"
        variant="ghost"
        size="lg"
        disabled={disabled}
        title={t("limit")}
        onClick={() => input.current?.click()}
        className="font-normal"
      >
        <Paperclip aria-hidden className="text-muted-foreground" />
        {t("attach")}
      </Button>
    </>
  );
}

/** The files that go with a mail being written, and the ones still on their way. */
export function AttachedFiles({
  files,
  uploads,
  onRemove,
  className,
}: {
  files: readonly Attachment[];
  uploads: readonly { id: string; name: string }[];
  onRemove: (fileId: string) => void;
  className?: string;
}) {
  const t = useTranslations("mail.files");
  if (files.length + uploads.length === 0) return null;
  const bytes = files.reduce((total, { size }) => total + size, 0);
  const inMegabytes = (size: number) => Math.ceil((size / 1024 / 1024) * 10) / 10;
  return (
    <div className={cn("text-[13.5px]", className)}>
      <ul aria-label={t("label")} className="max-h-32 overflow-auto">
        {files.map(({ id, name }) => (
          <li key={id} className="flex items-center gap-2">
            <Paperclip aria-hidden className="text-muted-foreground size-4 shrink-0" />
            <span className="truncate">{name}</span>
            <Button
              type="button"
              variant="ghost"
              size="icon-sm"
              aria-label={t("remove", { name })}
              onClick={() => onRemove(id)}
            >
              <X aria-hidden className="text-muted-foreground" />
            </Button>
          </li>
        ))}
        {uploads.map(({ id, name }) => (
          <li
            key={id}
            role="status"
            className="text-muted-foreground flex min-h-8 items-center gap-2"
          >
            <Paperclip aria-hidden className="size-4 shrink-0" />
            <span className="truncate">{t("uploading", { name })}</span>
          </li>
        ))}
      </ul>
      <p
        className={cn("text-muted-foreground text-[13px]", bytes > MAX_MAIL_BYTES && "text-error")}
      >
        {t("total", { used: inMegabytes(bytes), most: inMegabytes(MAX_MAIL_BYTES) })}
      </p>
    </div>
  );
}

/** Names the files to attach once more, as only text is kept when the user leaves the mail. */
export function LostFiles({
  files,
  attached,
  className,
}: {
  files: readonly Attachment[];
  /** The files that are there or on their way, which need no word. */
  attached: readonly { name: string }[];
  className?: string;
}) {
  const t = useTranslations("mail.files");
  const names = files
    .map(({ name }) => name)
    .filter((it) => !attached.some((file) => file.name === it));
  if (names.length === 0) return null;
  return (
    <p className={cn("text-[13.5px]", className)}>
      {t("attachAgain", { files: [...new Set(names)].join(", ") })}
    </p>
  );
}
