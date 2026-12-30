"use client";

import { useTranslations } from "next-intl";

import type { FilterOption, FilterPopoverLabels } from "@oba/ui/sky/filter-popover";
import { TablePagination } from "@oba/ui/sky/table-pagination";

/**
 * The translator of the `listParts` messages: the Filter popover, the clear
 * button of a list search (`clearSearch`) and the button of a filtered empty
 * list that clears the search and every filter (`clearFilters`).
 */
export type ListPartsTranslator = ReturnType<typeof useTranslations<"listParts">>;

/** The texts of every Filter popover in Skills. */
export function filterLabels(t: ListPartsTranslator): FilterPopoverLabels {
  return {
    trigger: t("filter.trigger"),
    chooseCategory: t("filter.chooseCategory"),
    searchOptions: t("filter.searchOptions"),
    noOptions: t("filter.noOptions"),
    loading: t("filter.loading"),
    clear: t("filter.clear"),
  };
}

/**
 * The options of a filter category, with the chosen value kept among them
 * when the list no longer offers it, as after a shared link to a machine
 * that has since gone: its row stays ticked, so it can be cleared.
 */
export function withChosen(options: FilterOption[], value: string | null): FilterOption[] {
  if (value === null) return options;
  for (const option of options) {
    if (option.value === value) return options;
  }
  return [...options, { value, label: value }];
}

/** The page fields of a paged Skills answer. */
export type ListPage = {
  currentPage: number;
  totalPages: number;
  totalElements: number;
};

/**
 * The paging row below a paged list, shown only when there is more than one
 * page. Skills' lists run newest first, so the way back is "Newer".
 */
export function ListPagination({
  pagination,
  noun,
  onPageChange,
}: {
  pagination: ListPage | null | undefined;
  /** The plural of what the list holds, such as "sessions". */
  noun: string;
  onPageChange: (page: number) => void;
}) {
  const t = useTranslations("listParts");
  if (!pagination || pagination.totalPages <= 1) return null;
  return (
    <TablePagination
      page={pagination.currentPage}
      totalPages={pagination.totalPages}
      onPageChange={onPageChange}
      label={t("pagination.label")}
      previousLabel={t("pagination.newer")}
      nextLabel={t("pagination.older")}
      summary={t("pagination.summary", {
        page: String(pagination.currentPage),
        pages: String(pagination.totalPages),
        total: String(pagination.totalElements),
        noun,
      })}
    />
  );
}
