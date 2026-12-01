"use client";

import { useMemo } from "react";
import type { SelectOption } from "@oba/shared/features/form";
import { useDocumentTemplates } from "@/features/document-templates/hooks/use-document-templates";
import type { DocumentLanguage } from "@/features/document-templates/schemas";
import { signatureChoices, signatureTemplateQuery } from "../lib/signature";

/**
 * The options of a mail's signature select: the organization's usable
 * signatures in the mail's language, by name. `error` is set when the list
 * could not be loaded, so the select can say why it is empty.
 */
export function useSignatureOptions(language: DocumentLanguage, { enabled = true } = {}) {
  const query = useMemo(() => signatureTemplateQuery(language), [language]);
  const templates = useDocumentTemplates(query, { enabled });

  const options = useMemo(
    (): SelectOption[] =>
      signatureChoices(templates.data?.data ?? [], language).map((template) => ({
        value: template.id,
        label: template.name,
      })),
    [templates.data?.data, language]
  );

  return {
    options,
    isLoading: templates.data === undefined && templates.isFetching,
    error: templates.isError ? templates.error : null,
  };
}
