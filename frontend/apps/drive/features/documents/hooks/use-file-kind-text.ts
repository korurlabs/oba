"use client";

import { useCallback } from "react";
import { useLocale, useTranslations } from "next-intl";
import { isFileDocument, type DocumentListItem } from "@oba/shared/features/documents/schemas";
import { fileExtension, formatFileSize } from "../lib/document-file";

const NAMED_KINDS: Partial<Record<string, "word" | "excel" | "powerpoint">> = {
  doc: "word",
  docx: "word",
  xls: "excel",
  xlsx: "excel",
  ppt: "powerpoint",
  pptx: "powerpoint",
};

/** What a document is and how large, as "Word document, 248 KB" or "PDF, 1.2 MB". */
export function useFileKindText() {
  const t = useTranslations("documents.kinds");
  const locale = useLocale();

  return useCallback(
    (document: DocumentListItem): string => {
      if (!isFileDocument(document)) return t("document");
      const extension = fileExtension(document.fileName ?? "");
      const named = NAMED_KINDS[extension];
      const kind = named ? t(named) : extension ? extension.toUpperCase() : t("file");
      if (document.fileSize === null) return kind;
      return `${kind}, ${formatFileSize(document.fileSize, locale)}`;
    },
    [t, locale]
  );
}
