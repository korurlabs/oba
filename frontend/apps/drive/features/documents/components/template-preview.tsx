"use client";

import { useTranslations } from "next-intl";
import { ExternalLink } from "lucide-react";
import type { DocumentTemplateDetail } from "@oba/shared/features/document-templates/schemas";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { PdfPage } from "@/components/pdf-page";

/**
 * What the document starts with, beside the form when there is room: the
 * template's PDF, with a link that opens the full file, or that there is
 * nothing yet.
 */
export function TemplatePreview({
  template,
  templatesHref,
}: {
  template: DocumentTemplateDetail | null;
  templatesHref: string;
}) {
  const t = useTranslations("documents");
  const tTemplates = useTranslations("documentTemplates");
  return (
    <section
      aria-label={t("detail.preview")}
      className="flex min-w-0 flex-1 flex-col items-center gap-3 px-8 pt-6 max-[1023px]:hidden"
    >
      {template?.pdfUrl ? (
        <>
          <a
            href={template.pdfUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="text-link inline-flex items-center gap-1 text-[13px] hover:underline"
          >
            <ExternalLink className="size-3.5" aria-hidden="true" />
            {tTemplates("openPdf")}
          </a>
          <div className="flex min-h-0 w-full flex-1 justify-center">
            <PdfPage
              url={template.pdfUrl}
              title={tTemplates("previewFrameTitle", { name: template.name })}
              className="max-h-full"
            />
          </div>
        </>
      ) : (
        <p className="bg-card text-muted-foreground w-full max-w-[640px] flex-1 rounded-t-lg border border-b-0 px-[72px] py-[60px] text-sm shadow-(--paper-shadow)">
          {template ? tTemplates("previewNoFiles") : t("create.startsEmpty")}{" "}
          {!template && (
            <Link href={templatesHref} className="text-link hover:underline">
              {t("create.chooseTemplate")}
            </Link>
          )}
        </p>
      )}
    </section>
  );
}
