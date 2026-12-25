"use client";

import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { cn } from "@/lib/utils";

/** The steps of a new document after its template: its fields, then its folder. */
export type CreateStep = "fields" | "place";

const STEPS = ["template", "fields", "place"] as const;

/**
 * Where the user is while making a document. A step already done is a way
 * back to it: the template to the templates, the fields to the form.
 */
export function CreateSteps({
  step,
  templatesHref,
  onBack,
}: {
  step: CreateStep;
  templatesHref: string;
  onBack: () => void;
}) {
  const t = useTranslations("documents.create");
  const current = STEPS.indexOf(step);

  return (
    <ol
      aria-label={t("steps.label")}
      className="flex items-center gap-[18px] max-[767px]:w-full max-[767px]:pl-2"
    >
      {STEPS.map((name, index) => {
        const isCurrent = index === current;
        const content = (
          <>
            <span
              aria-hidden="true"
              className={cn(
                "grid size-[22px] shrink-0 place-items-center rounded-md border text-xs font-semibold",
                isCurrent
                  ? "border-primary bg-primary text-primary-foreground"
                  : index < current
                    ? "bg-tint text-link border-transparent"
                    : "border-input text-muted-foreground"
              )}
            >
              {index + 1}
            </span>
            {/* Without room for every name, the current one alone is written out. */}
            <span className={cn(!isCurrent && "max-[767px]:sr-only")}>{t(`steps.${name}`)}</span>
          </>
        );
        const className = "flex items-center gap-2 text-[13px]";
        return (
          <li key={name} aria-current={isCurrent ? "step" : undefined}>
            {name === "template" ? (
              <Link href={templatesHref} className={cn(className, "hover:underline")}>
                {content}
              </Link>
            ) : index < current ? (
              <button
                type="button"
                onClick={onBack}
                className={cn(className, "cursor-pointer hover:underline")}
              >
                {content}
              </button>
            ) : (
              <span
                className={cn(className, isCurrent ? "font-semibold" : "text-muted-foreground")}
              >
                {content}
              </span>
            )}
          </li>
        );
      })}
    </ol>
  );
}
