"use client";

import { useTranslations } from "next-intl";
import type { DocumentTemplateDetail } from "@oba/shared/features/document-templates/schemas";
import { Link } from "@oba/shared/libs/i18n/navigation";

/**
 * What the document starts with, beside the form when there is room: the
 * template's PDF, or that there is nothing yet.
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
      className="flex min-w-0 flex-1 justify-center px-8 pt-6 max-[1023px]:hidden"
    >
      <div className="bg-card w-full max-w-[640px] overflow-hidden rounded-t-lg border border-b-0 shadow-(--paper-shadow)">
        {template?.pdfUrl ? (
          <iframe
            src={template.pdfUrl}
            title={tTemplates("previewFrameTitle", { name: template.name })}
            className="size-full"
          />
        ) : (
          <p className="text-muted-foreground px-[72px] py-[60px] text-sm">
            {template ? tTemplates("previewNoFiles") : t("create.startsEmpty")}{" "}
            {!template && (
              <Link href={templatesHref} className="text-link hover:underline">
                {t("create.chooseTemplate")}
              </Link>
            )}
          </p>
        )}
      </div>
    </section>
  );
}
