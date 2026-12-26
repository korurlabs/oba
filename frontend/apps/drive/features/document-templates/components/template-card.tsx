"use client";

import { useTranslations } from "next-intl";
import type { DocumentTemplateListItem } from "@oba/shared/features/document-templates/schemas";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { PaperSheet, PaperSurface } from "@/components/paper-sheet";
import { cn } from "@/lib/utils";
import { useTemplateChangedText } from "../hooks/use-template-changed-text";

/**
 * A template of the gallery. A click selects it; "Use", which shows on hover
 * and on keyboard focus, starts a document from it. A template still without
 * its files has a dashed edge and says so.
 */
export function TemplateCard({
  template,
  selected,
  createHref,
  onSelect,
}: {
  template: DocumentTemplateListItem;
  selected: boolean;
  /** Where a document from this template is made; null when the user can not make one. */
  createHref: string | null;
  onSelect: () => void;
}) {
  const t = useTranslations("documentTemplates");
  const changedText = useTemplateChangedText();
  const type = t(`types.${template.type}`);

  return (
    <div
      className={cn(
        "group hover:border-primary relative min-h-[206px] rounded-lg border transition-colors motion-reduce:transition-none",
        !template.ready && "border-line-strong border-dashed",
        selected ? "border-primary bg-tint corner-marks" : "bg-card"
      )}
    >
      <button
        type="button"
        aria-pressed={selected}
        onClick={onSelect}
        className="flex size-full cursor-pointer flex-col items-stretch overflow-hidden rounded-[inherit] text-left"
      >
        <PaperSurface className="h-[136px] border-b">
          <PaperSheet className="top-[42px] h-[150px] w-[116px] gap-[7px] px-[13px] py-3.5" />
          <span
            className={cn(
              "absolute top-2.5 left-2.5 rounded-sm px-[7px] py-px text-xs leading-[18px] font-medium",
              template.ready
                ? "bg-card dark:bg-tint text-link"
                : "bg-warning-light text-warning-text"
            )}
          >
            {template.ready ? type : t("needsFilesTag", { type })}
          </span>
        </PaperSurface>
        <span className="flex flex-col gap-[3px] px-3.5 pt-[11px] pb-3">
          <span className="text-[13.5px] font-semibold wrap-anywhere">{template.name}</span>
          <span className="text-muted-foreground text-[12.5px]">
            {[
              t(`languages.${template.language}`),
              template.legalEntityShortName,
              changedText(template.updatedAt),
            ]
              .filter(Boolean)
              .join(", ")}
          </span>
        </span>
      </button>
      {createHref !== null && (
        <Button
          asChild
          className="absolute top-[94px] right-2.5 h-[30px] px-3.5 text-[12.5px] font-semibold not-group-hover:not-focus-visible:pointer-events-none not-group-hover:not-focus-visible:opacity-0"
        >
          <Link href={createHref} aria-label={t("useNamed", { name: template.name })}>
            {t("use")}
          </Link>
        </Button>
      )}
    </div>
  );
}
