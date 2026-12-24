"use client";

import { useRef } from "react";
import { useTranslations } from "next-intl";
import { Upload } from "lucide-react";
import { Button } from "@oba/ui/sky/button";

export interface DocumentUploadButtonProps {
  /** Off while a batch is on its way, so two batches never mix in one progress list. */
  disabled: boolean;
  onFiles: (files: File[]) => void;
}

/** Picks one or more files from the computer to upload into the open folder. */
export function DocumentUploadButton({ disabled, onFiles }: DocumentUploadButtonProps) {
  const t = useTranslations("documents");
  const input = useRef<HTMLInputElement>(null);

  return (
    <>
      <Button
        type="button"
        variant="outline"
        disabled={disabled}
        onClick={() => input.current?.click()}
      >
        <Upload aria-hidden="true" />
        {t("upload.button")}
      </Button>
      <input
        ref={input}
        type="file"
        multiple
        hidden
        aria-hidden="true"
        tabIndex={-1}
        onChange={(event) => {
          const files = Array.from(event.target.files ?? []);
          // Cleared, so picking the same file again starts a new upload.
          event.target.value = "";
          onFiles(files);
        }}
      />
    </>
  );
}
