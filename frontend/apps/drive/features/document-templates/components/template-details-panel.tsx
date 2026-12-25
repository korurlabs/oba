"use client";

import { useTranslations } from "next-intl";
import { Eye, Trash2, X } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import type { DocumentTemplateListItem } from "@oba/shared/features/document-templates/schemas";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { DetailsFrame, DetailsRow } from "@/components/details-frame";
import { PaperSheet, PaperSurface } from "@/components/paper-sheet";
import { useTemplateChangedText } from "../hooks/use-template-changed-text";

/**
 * What is known of the selected template, with what the user can do with it.
 * Every member opens its preview; `onEdit` and `onDelete` are null for a
 * member who is no admin, as the server refuses their changes.
 */
export function TemplateDetailsPanel({
  template,
  createHref,
  onPreview,
  onEdit,
  onDelete,
  onClose,
}: {
  template: DocumentTemplateListItem;
  /** Where a document from this template is made; null when the user can not make one. */
  createHref: string | null;
  onPreview: () => void;
  onEdit: (() => void) | null;
  onDelete: (() => void) | null;
  onClose: () => void;
}) {
  const t = useTranslations("documentTemplates");
  const { formatDateTime } = useDateFormat();
  const changedText = useTemplateChangedText();

  return (
    <DetailsFrame label={t("details")} subject={template.name} onClose={onClose}>
      <div className="relative shrink-0">
        <PaperSurface className="h-[150px] rounded-lg border">
          <PaperSheet className="top-[18px] h-40 w-32 gap-[7px] px-[13px] py-3.5" />
        </PaperSurface>
        <Button
          variant="ghost"
          size="icon-sm"
          aria-label={t("closeDetails")}
          onClick={onClose}
          className="absolute top-1.5 right-1.5"
        >
          <X aria-hidden="true" />
        </Button>
      </div>
      <h2 className="mt-4 text-[15px] leading-[1.4] wrap-anywhere">{template.name}</h2>
      <p className="text-muted-foreground mt-0.5 text-[12.5px]">
        {`${t(`types.${template.type}`)}, ${changedText(template.updatedAt)}`}
      </p>
      <div className="mt-3.5 flex flex-wrap gap-2">
        {createHref !== null && (
          <Button asChild className="px-[18px] text-[13px] font-semibold">
            <Link href={createHref}>{t("useTemplate")}</Link>
          </Button>
        )}
        {onEdit && (
          <Button variant="outline" className="px-3.5 text-[13px]" onClick={onEdit}>
            {t("editAction")}
          </Button>
        )}
      </div>
      {!template.ready && (
        <p className="text-warning-text mt-3.5 text-[13px]">{t("previewNoFiles")}</p>
      )}
      <h3 className="mt-5 mb-1.5 border-t pt-4 text-sm">{t("details")}</h3>
      <dl className="text-[13px] leading-[1.45]">
        <DetailsRow label={t("columns.type")}>{t(`types.${template.type}`)}</DetailsRow>
        <DetailsRow label={t("columns.language")}>{t(`languages.${template.language}`)}</DetailsRow>
        <DetailsRow label={t("columns.legalEntity")}>
          {template.legalEntityShortName ?? t("legalEntityAll")}
        </DetailsRow>
        <DetailsRow label={t("columns.ready")}>
          {t(template.ready ? "ready.yes" : "ready.no")}
        </DetailsRow>
        <DetailsRow label={t("columns.updatedAt")}>
          <span className="font-mono text-xs">{formatDateTime(template.updatedAt)}</span>
        </DetailsRow>
      </dl>
      <div className="mt-3.5 flex flex-wrap gap-1 border-t pt-2.5">
        <Button variant="ghost" className="-ml-2.5 px-2.5 text-[13px]" onClick={onPreview}>
          <Eye aria-hidden="true" />
          {t("previewAction")}
        </Button>
        {onDelete && (
          <Button variant="ghost" className="px-2.5 text-[13px]" onClick={onDelete}>
            <Trash2 aria-hidden="true" />
            {t("deleteAction")}
          </Button>
        )}
      </div>
    </DetailsFrame>
  );
}
