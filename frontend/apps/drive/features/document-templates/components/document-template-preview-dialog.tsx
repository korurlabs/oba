"use client";

import { useRef } from "react";
import { useTranslations } from "next-intl";
import { Download, ExternalLink } from "lucide-react";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";
import { LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { PdfPage } from "@/components/pdf-page";
import { useDocumentTemplate } from "@oba/shared/features/document-templates/hooks/use-document-templates";
import { documentTemplateErrorText } from "@oba/shared/features/document-templates/lib/document-template-error";
import type { DocumentTemplateDetail } from "@oba/shared/features/document-templates/schemas";

export interface DocumentTemplatePreviewDialogProps {
  /** The template to show; null keeps the dialog closed. */
  templateId: string | null;
  onOpenChange: (open: boolean) => void;
}

/**
 * The read-only view of a template that every member may open: its PDF shown inline,
 * with links that open it in a new tab and download it, or for a signature without a
 * PDF a link that downloads its HTML. It opens from a template's row and from the edit dialog.
 * The links are signed for a short time, so the template is loaded again each time
 * the dialog opens.
 */
export function DocumentTemplatePreviewDialog({
  templateId,
  onOpenChange,
}: DocumentTemplatePreviewDialogProps) {
  const t = useTranslations("documentTemplates");
  const tErrors = useTranslations("errors");
  const open = templateId !== null;
  const template = useDocumentTemplate(templateId ?? "", { enabled: open });
  const stored = template.data?.data;
  // The dialog opens from a button rather than a DialogTrigger, so Radix has no
  // trigger to hand the focus back to and would drop it on the page body.
  const opener = useRef<HTMLElement | null>(null);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent
        className="sm:max-w-4xl"
        onOpenAutoFocus={() => {
          opener.current =
            document.activeElement instanceof HTMLElement ? document.activeElement : null;
        }}
        onCloseAutoFocus={(event) => {
          if (opener.current === null) return;
          event.preventDefault();
          opener.current.focus();
          opener.current = null;
        }}
      >
        <DialogHeader className="min-w-0">
          <DialogTitle className="truncate">{stored?.name ?? t("previewTitle")}</DialogTitle>
          <DialogDescription>
            {stored
              ? `${t(`types.${stored.type}`)} · ${t(`languages.${stored.language}`)}`
              : t("previewDescription")}
          </DialogDescription>
        </DialogHeader>
        {template.isError && stored === undefined ? (
          <LoadError
            title={t("loadOneError")}
            message={documentTemplateErrorText(template.error, t, "errors.loadHint")}
            retryLabel={tErrors("tryAgain")}
            onRetry={() => void template.refetch()}
          />
        ) : stored === undefined ? (
          <TableLoading label={t("loadingOne")} />
        ) : (
          <DocumentTemplatePreviewContent key={stored.id} template={stored} />
        )}
      </DialogContent>
    </Dialog>
  );
}

/**
 * The read-only content of a template: the embedded PDF, with links that open it in
 * a new tab and download it. Storage serves the signed PDF link as application/pdf
 * and inline, so the frame shows it in place. A signature may have its HTML only;
 * it then gets a download link, not an embedded view or a new tab: storage serves
 * the signed HTML link as an attachment, so markup is never rendered on the storage
 * origin, and a new tab would only open blank and download the file. `noFilesText`
 * replaces the text shown
 * while no files are stored.
 */
export function DocumentTemplatePreviewContent({
  template,
  noFilesText,
}: {
  template: Pick<DocumentTemplateDetail, "name" | "pdfUrl"> &
    Partial<Pick<DocumentTemplateDetail, "htmlUrl">>;
  noFilesText?: string;
}) {
  const t = useTranslations("documentTemplates");

  if (!template.pdfUrl && template.htmlUrl) {
    return (
      <div className="flex flex-col gap-3">
        <p className="text-muted-foreground text-sm">{t("previewHtmlOnly")}</p>
        <a
          href={template.htmlUrl}
          download={`${template.name}.html`}
          className="text-primary inline-flex items-center gap-1 self-start text-sm hover:underline"
        >
          <Download className="size-4" aria-hidden="true" />
          {t("downloadHtml")}
        </a>
      </div>
    );
  }

  if (!template.pdfUrl) {
    return <p className="text-muted-foreground text-sm">{noFilesText ?? t("previewNoFiles")}</p>;
  }

  return (
    <div className="flex flex-col gap-3">
      <div className="bg-thumb flex justify-center overflow-hidden rounded-lg border px-3 pt-3 sm:px-6 sm:pt-5">
        <PdfPage
          url={template.pdfUrl}
          title={t("previewFrameTitle", { name: template.name })}
          className="max-h-[62vh]"
        />
      </div>
      <div className="flex flex-wrap gap-4">
        <a
          href={template.pdfUrl}
          target="_blank"
          rel="noopener noreferrer"
          className="text-primary inline-flex items-center gap-1 text-sm hover:underline"
        >
          <ExternalLink className="size-4" aria-hidden="true" />
          {t("openPdf")}
        </a>
        <a
          href={template.pdfUrl}
          download={`${template.name}.pdf`}
          className="text-primary inline-flex items-center gap-1 text-sm hover:underline"
        >
          <Download className="size-4" aria-hidden="true" />
          {t("downloadPdf")}
        </a>
      </div>
    </div>
  );
}
