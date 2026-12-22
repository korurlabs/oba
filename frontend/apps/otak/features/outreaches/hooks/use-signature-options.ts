"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import type { SelectOption } from "@oba/shared/features/form";
import { useDocumentTemplates } from "@oba/shared/features/document-templates/hooks/use-document-templates";
import type { DocumentLanguage } from "@oba/shared/features/document-templates/schemas";
import { signatureOptions, signatureTemplateQuery } from "../lib/signature";

/**
 * The options of a mail's signature select: the organization's usable
 * signatures in the mail's language, by name, plus `selectedId` when it is no
 * longer one of them. `error` is set when the list could not be loaded, so
 * the select can say why it is empty.
 */
export function useSignatureOptions(
  language: DocumentLanguage,
  { enabled = true, selectedId = "" }: { enabled?: boolean; selectedId?: string } = {}
) {
  const t = useTranslations("outreaches");
  const query = useMemo(() => signatureTemplateQuery(language), [language]);
  const templates = useDocumentTemplates(query, { enabled });

  const options = useMemo(
    (): SelectOption[] =>
      // Until the list has loaded, a stored signature is not known to be unavailable.
      templates.data === undefined
        ? []
        : signatureOptions(
            templates.data.data ?? [],
            language,
            selectedId,
            t("form.signatureUnavailable")
          ),
    [templates.data, language, selectedId, t]
  );

  return {
    options,
    isLoading: templates.data === undefined && templates.isFetching,
    error: templates.isError ? templates.error : null,
  };
}
