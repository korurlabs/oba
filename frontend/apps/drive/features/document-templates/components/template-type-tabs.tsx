"use client";

import { useTranslations } from "next-intl";
import {
  DocumentTypeSchema,
  type DocumentTemplateListItem,
  type DocumentType,
} from "@oba/shared/features/document-templates/schemas";
import { cn } from "@/lib/utils";

/**
 * Narrows the gallery to one type of template. `templates` are all templates
 * the search and the other filters leave, of any type: then each type that has
 * some is named with its number. Without them, as when there are too many to
 * load at once, every type is named and none is counted.
 */
export function TemplateTypeTabs({
  templates,
  type,
  onChange,
}: {
  templates: readonly DocumentTemplateListItem[] | null;
  type: DocumentType | null;
  onChange: (type: DocumentType | null) => void;
}) {
  const t = useTranslations("documentTemplates");
  const countOf = (option: DocumentType) =>
    templates?.filter((template) => template.type === option).length;
  // The open type stays in view, also when nothing is left of it.
  const options = DocumentTypeSchema.options.filter(
    (option) => option === type || countOf(option) !== 0
  );

  return (
    <div
      role="group"
      aria-label={t("categories.label")}
      className="flex min-w-0 gap-1 overflow-x-auto"
    >
      <Tab active={type === null} count={templates?.length} onClick={() => onChange(null)}>
        {t("categories.all")}
      </Tab>
      {options.map((option) => (
        <Tab
          key={option}
          active={option === type}
          count={countOf(option)}
          onClick={() => onChange(option)}
        >
          {t(`types.${option}`)}
        </Tab>
      ))}
    </div>
  );
}

function Tab({
  active,
  count,
  onClick,
  children,
}: {
  active: boolean;
  count: number | undefined;
  onClick: () => void;
  children: string;
}) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={cn(
        "flex h-10 shrink-0 cursor-pointer items-center gap-[7px] border-b-2 px-2.5 text-[13px] whitespace-nowrap",
        active
          ? "border-primary text-strong font-semibold"
          : "text-muted-foreground hover:text-foreground border-transparent"
      )}
    >
      {children}
      {count !== undefined && (
        <span className="bg-neutral-tint text-muted-foreground rounded-sm px-1.5 text-[11.5px] leading-[18px] font-medium">
          {count}
        </span>
      )}
    </button>
  );
}
