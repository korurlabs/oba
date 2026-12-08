"use client";

import { useTranslations } from "next-intl";
import { ChevronRight } from "lucide-react";
import { cn } from "@/lib/utils";
import type { RequirementListResponse } from "../schemas";

interface RequirementTitleProps {
  requirement: RequirementListResponse;
  isExpanded: boolean;
  onToggle: (requirementId: string) => void;
}

/**
 * The title cell: a toggle that opens the row inline to show what the
 * requirement asks and how it looks in practice. Both texts are our own
 * words; the title is ISO's short English title.
 */
export function RequirementTitle({ requirement, isExpanded, onToggle }: RequirementTitleProps) {
  const t = useTranslations("compliance.soa");
  const detailsId = `requirement-details-${requirement.id}`;
  return (
    <div className="flex min-w-0 flex-col gap-2 py-1">
      <button
        type="button"
        aria-expanded={isExpanded}
        aria-controls={detailsId}
        onClick={() => onToggle(requirement.id)}
        className="text-foreground hover:text-primary focus-visible:ring-ring flex min-w-0 items-start gap-1.5 text-left text-sm font-medium outline-none focus-visible:ring-2"
      >
        <ChevronRight
          aria-hidden
          className={cn("mt-0.5 size-4 shrink-0 transition-transform", isExpanded && "rotate-90")}
        />
        <span lang="en">{requirement.title}</span>
      </button>
      {isExpanded && (
        <dl id={detailsId} className="flex flex-col gap-2 pl-5.5">
          <div className="flex flex-col gap-0.5">
            <dt className="kazan-grid-label">{t("details.description")}</dt>
            <dd className="text-foreground/85 text-sm leading-relaxed break-words whitespace-pre-line">
              {requirement.description}
            </dd>
          </div>
          <div className="flex flex-col gap-0.5">
            <dt className="kazan-grid-label">{t("details.guidance")}</dt>
            <dd className="text-foreground/85 text-sm leading-relaxed break-words whitespace-pre-line">
              {requirement.guidance}
            </dd>
          </div>
        </dl>
      )}
    </div>
  );
}
