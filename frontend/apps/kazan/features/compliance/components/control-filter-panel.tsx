"use client";

import { useTranslations } from "next-intl";
import { Check } from "lucide-react";
import { ChatChannelFilterPopover } from "@/features/chat/components/chat-channel-filter-popover";
import type { ChatChannelFilterCategory } from "@/features/chat/components/chat-channel-filter-popover";
import { cn } from "@/lib/utils";
import {
  UNCATEGORIZED,
  countControlFilters,
  useControlFilterParams,
  type ControlCategoryFilter,
} from "../hooks/use-control-filter-params";
import { CONTROL_CATEGORIES, CONTROL_STATUSES, type ControlStatus } from "../schemas";

/** The fields of the panel. */
type ControlFilterField = "category" | "status";

const CATEGORY_OPTIONS: readonly ControlCategoryFilter[] = [...CONTROL_CATEGORIES, UNCATEGORIZED];

const OPTION_ROW_CLASS =
  "flex w-full items-center gap-2.5 rounded-[6px] px-2 py-1.5 text-left text-sm transition-colors";

/**
 * The Category and Status filters of the controls page, behind a funnel badged
 * with the number of the two that narrow the list. Each takes one value, as
 * the URL keys `category` and `status` hold one; choosing the chosen value
 * again removes it. The state is the URL's, so the overview's category links,
 * a reload and a shared link all open the same list.
 */
export function ControlFilterPanel() {
  const t = useTranslations("compliance");
  const [filters, setFilters] = useControlFilterParams();
  const { category, status } = filters;

  const toggleCategory = (value: ControlCategoryFilter) =>
    void setFilters({ category: category === value ? null : value });
  const toggleStatus = (value: ControlStatus) =>
    void setFilters({ status: status === value ? null : value });
  const clearAll = () => void setFilters({ category: null, status: null });

  const categories: (ChatChannelFilterCategory & { key: ControlFilterField })[] = [
    { key: "category", label: t("controls.filter.category"), count: category ? 1 : 0 },
    { key: "status", label: t("controls.filter.status"), count: status ? 1 : 0 },
  ];

  const renderOptions = (key: string) => (
    <div className="flex-1 overflow-y-auto px-3 py-2">
      {key === "category" ? (
        <FilterOptions
          options={CATEGORY_OPTIONS}
          chosen={category}
          label={(value) => t(`categories.${value}`)}
          onToggle={toggleCategory}
        />
      ) : (
        <FilterOptions
          options={CONTROL_STATUSES}
          chosen={status}
          label={(value) => t(`statuses.${value}`)}
          onToggle={toggleStatus}
        />
      )}
    </div>
  );

  return (
    <ChatChannelFilterPopover
      activeCount={countControlFilters(filters)}
      categories={categories}
      renderOptions={renderOptions}
      onClearAll={clearAll}
    />
  );
}

function FilterOptions<V extends string>({
  options,
  chosen,
  label,
  onToggle,
}: {
  options: readonly V[];
  chosen: V | null;
  label: (value: V) => string;
  onToggle: (value: V) => void;
}) {
  return (
    <div className="space-y-1">
      {options.map((value) => {
        const isChosen = value === chosen;
        return (
          <button
            key={value}
            type="button"
            aria-pressed={isChosen}
            onClick={() => onToggle(value)}
            className={cn(
              OPTION_ROW_CLASS,
              "cursor-pointer",
              isChosen ? "bg-app-menu-current" : "hover:bg-app-menu-hover"
            )}
          >
            <span className="min-w-0 flex-1 truncate">{label(value)}</span>
            {isChosen && <Check className="text-primary h-4 w-4 shrink-0" aria-hidden />}
          </button>
        );
      })}
    </div>
  );
}
