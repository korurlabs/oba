"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { AlertCircle, Check, Loader2 } from "lucide-react";
import { SenseySearchInput } from "@oba/shared/components/sensey-search-input";
import {
  ChatChannelFilterPopover,
  type ChatChannelFilterCategory,
} from "@/features/chat/components/chat-channel-filter-popover";
import { cn } from "@/lib/utils";

/** One value a register filter offers. */
export interface RegisterFilterOption {
  value: string;
  label: string;
}

/**
 * A searchable list of options, for a field with more values than a reader
 * scans, such as the assets or controls a risk is linked to.
 */
export interface RegisterFilterSearch {
  /**
   * Sends the typed text to the server, which then returns the options. Left
   * out, the options are narrowed by label in the browser.
   */
  onSearchChange?: (value: string) => void;
  isLoading?: boolean;
  /** True when the options could not be loaded. */
  isError?: boolean;
}

/** One field of a register's filter panel: it takes one value, as its URL key holds one. */
export interface RegisterFilterField {
  key: string;
  label: string;
  options: readonly RegisterFilterOption[];
  /** The chosen value, or null when the field does not narrow the list. */
  chosen: string | null;
  onChange: (value: string | null) => void;
  /**
   * The value the list takes when the field is left alone, such as the new
   * finds of the review queue: chosen, it does not count as narrowing.
   */
  defaultValue?: string;
  search?: RegisterFilterSearch;
}

const OPTION_ROW_CLASS =
  "flex w-full items-center gap-2.5 rounded-[6px] px-2 py-1.5 text-left text-sm transition-colors";

/**
 * The filters of a compliance register behind one funnel, badged with the
 * number of fields that narrow the list. Each field takes one value; choosing
 * the chosen value again removes it. The state is the caller's, kept in the
 * URL, so a reload or a shared link opens the same list.
 */
export function RegisterFilterPanel({
  fields,
  onClearAll,
}: {
  fields: readonly RegisterFilterField[];
  onClearAll: () => void;
}) {
  const categories: ChatChannelFilterCategory[] = fields.map((field) => ({
    key: field.key,
    label: field.label,
    count: field.chosen && field.chosen !== field.defaultValue ? 1 : 0,
  }));
  const activeCount = categories.filter((category) => category.count > 0).length;

  const renderOptions = (key: string) => {
    const field = fields.find((candidate) => candidate.key === key);
    if (!field) return null;
    return field.search ? (
      <SearchableOptions field={field} search={field.search} />
    ) : (
      <div className="flex-1 overflow-y-auto px-3 py-2">
        <OptionList field={field} options={field.options} />
      </div>
    );
  };

  return (
    <ChatChannelFilterPopover
      activeCount={activeCount}
      categories={categories}
      renderOptions={renderOptions}
      onClearAll={onClearAll}
    />
  );
}

/**
 * A field's options under a search box. The chosen option always stays
 * listed, so the reader can remove it whatever the search.
 */
function SearchableOptions({
  field,
  search,
}: {
  field: RegisterFilterField;
  search: RegisterFilterSearch;
}) {
  const tFilters = useTranslations("filters");
  const t = useTranslations("compliance.filterPanel");
  const [optionSearch, setOptionSearch] = useState("");

  const handleSearchChange = (value: string | undefined) => {
    setOptionSearch(value ?? "");
    search.onSearchChange?.(value ?? "");
  };

  const needle = optionSearch.trim().toLowerCase();
  const visible =
    search.onSearchChange || !needle
      ? field.options
      : field.options.filter(
          (option) => option.value === field.chosen || option.label.toLowerCase().includes(needle)
        );

  return (
    <>
      <div className="border-b px-3 py-2">
        <SenseySearchInput
          placeholder={tFilters("searchOptions")}
          value={optionSearch}
          onSearchChange={handleSearchChange}
        />
      </div>
      <div className="flex-1 overflow-y-auto px-3 py-2">
        {/* On a failure the chosen option stays listed, so it can still be removed. */}
        {search.isError && (
          <p role="alert" className="text-destructive flex items-start gap-1.5 px-2 py-1 text-xs">
            <AlertCircle className="mt-px h-3.5 w-3.5 shrink-0" aria-hidden />
            {t("optionsUnavailable")}
          </p>
        )}
        {search.isLoading && visible.length === 0 ? (
          <p className="text-muted-foreground flex items-center gap-2 px-2 py-1.5 text-sm">
            <Loader2 className="size-4 shrink-0 animate-spin" aria-hidden />
            {t("loadingOptions")}
          </p>
        ) : visible.length === 0 ? (
          !search.isError && (
            <p className="text-muted-foreground px-2 py-1.5 text-sm">{t("noOptions")}</p>
          )
        ) : (
          <OptionList field={field} options={visible} />
        )}
      </div>
      {!search.onSearchChange && (
        <div className="text-muted-foreground shrink-0 border-t px-3 py-1.5 text-right text-xs">
          {tFilters("optionCount", { visible: visible.length, total: field.options.length })}
        </div>
      )}
    </>
  );
}

function OptionList({
  field,
  options,
}: {
  field: RegisterFilterField;
  options: readonly RegisterFilterOption[];
}) {
  return (
    <div className="space-y-1">
      {options.map((option) => {
        const isChosen = option.value === field.chosen;
        return (
          <button
            key={option.value}
            type="button"
            aria-pressed={isChosen}
            onClick={() => field.onChange(isChosen ? null : option.value)}
            className={cn(
              OPTION_ROW_CLASS,
              "cursor-pointer",
              isChosen ? "bg-app-menu-current" : "hover:bg-app-menu-hover"
            )}
          >
            <span className="min-w-0 flex-1 truncate">{option.label}</span>
            {isChosen && <Check className="text-primary h-4 w-4 shrink-0" aria-hidden />}
          </button>
        );
      })}
    </div>
  );
}
