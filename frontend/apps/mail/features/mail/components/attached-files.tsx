"use client";

import { useRef } from "react";
import { Paperclip, X } from "lucide-react";
import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";
import { SIDE_BUTTON } from "@/lib/buttons";
import { cn } from "@/lib/utils";
import type { Upload } from "../hooks/use-uploads";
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
        className={cn(SIDE_BUTTON, "text-soft-foreground px-3 has-[>svg]:px-3")}
      >
        <Paperclip aria-hidden className="text-muted-foreground" />
        {t("attach")}
      </Button>
    </>
  );
}

function RemoveButton({ name, onClick }: { name: string; onClick: () => void }) {
  const t = useTranslations("mail.files");
  return (
    <Button
      type="button"
      variant="ghost"
      size="icon-sm"
      aria-label={t("remove", { name })}
      onClick={onClick}
    >
      <X aria-hidden className="text-muted-foreground" />
    </Button>
  );
}

/** The files that go with a mail being written, and the ones that are not stored yet. */
export function AttachedFiles({
  files,
  uploads,
  onRemove,
  onRetry,
  onDrop,
  className,
}: {
  files: readonly Attachment[];
  uploads: readonly Upload[];
  onRemove: (fileId: string) => void;
  /** For a file that was not stored, by the id of its upload. */
  onRetry: (uploadId: string) => void;
  onDrop: (uploadId: string) => void;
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
            <RemoveButton name={name} onClick={() => onRemove(id)} />
          </li>
        ))}
        {uploads.map(({ id, name, state }) => (
          <li
            key={id}
            // Twenty files that wait would be read out one by one.
            role={state === "waiting" ? undefined : "status"}
            className={cn(
              "text-muted-foreground flex min-h-8 items-center gap-2",
              state === "failed" && "text-error"
            )}
          >
            <Paperclip aria-hidden className="size-4 shrink-0" />
            <span className="truncate">{t(`states.${state}`, { name })}</span>
            {state === "failed" && (
              <Button
                type="button"
                variant="outline"
                size="sm"
                aria-label={t("retryFile", { name })}
                onClick={() => onRetry(id)}
              >
                {t("retry")}
              </Button>
            )}
            {state !== "running" && <RemoveButton name={name} onClick={() => onDrop(id)} />}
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
