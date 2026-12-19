"use client";

import { useTranslations } from "next-intl";
import { Badge } from "@oba/ui/sky/badge";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/lib/utils";
import { useControlRequirements } from "../hooks/use-control-requirements";
import { requirementHref } from "../lib/compliance-routes";
import { stopRowClick } from "./detail/item-link";

/**
 * The Annex A requirements a control meets, as chips that link to each
 * requirement's page with its title on hover. A control that meets none says
 * so in muted text, so the gap shows in the register; a control may serve
 * only the clauses of the standard, which are not Annex A requirements.
 * Clicks on a chip stay with the chip inside a clickable row or card.
 */
export function ControlRequirementChips({
  controlId,
  className,
}: {
  controlId: string;
  className?: string;
}) {
  const t = useTranslations("compliance.controls");
  const { requirements, isPending, isError } = useControlRequirements(controlId);

  if (isError) {
    return (
      <span className={cn("text-muted-foreground text-xs", className)}>
        {t("requirementsUnavailable")}
      </span>
    );
  }
  if (isPending || !requirements) {
    return <Skeleton className={cn("h-5 w-16", className)} aria-busy="true" />;
  }
  if (requirements.length === 0) {
    return (
      <span className={cn("text-muted-foreground text-xs italic", className)}>
        {t("noRequirement")}
      </span>
    );
  }
  return (
    <ul className={cn("flex flex-wrap gap-1", className)} aria-label={t("columns.requirements")}>
      {requirements.map((requirement) => (
        <li key={requirement.id}>
          <Badge
            asChild
            variant="outline"
            className="text-primary font-mono underline-offset-2 hover:underline"
          >
            <Link
              href={requirementHref(requirement.code)}
              title={requirement.title}
              onClick={stopRowClick}
            >
              {requirement.code}
            </Link>
          </Badge>
        </li>
      ))}
    </ul>
  );
}
