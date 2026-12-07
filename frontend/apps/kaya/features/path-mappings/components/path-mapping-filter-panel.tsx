"use client";

import { FilterPopover, type FilterCategory } from "@oba/ui/sky/filter-popover";
import { Toggle } from "@oba/ui/sky/toggle";
import { FILTER_LABELS } from "@/components/common/list-parts";

import type { PathMappingFilterParams } from "../hooks/use-path-mapping-filter-params";
import {
  AgentProviderSchema,
  SourceKindSchema,
  ProviderDeliveryMethodSchema,
  type AgentProvider,
  type SourceKind,
  type ProviderDeliveryMethod,
} from "../schemas";
import { canCompare } from "./provider-comparison";
import { DELIVERY_LABELS, SOURCE_KIND_LABELS, PROVIDER_LABELS } from "./provider-labels";

/**
 * The values of the panel's three categories cleared; the search and "Only
 * differences" sit outside it. Each is its default, which leaves the URL.
 */
export const NO_PANEL_FILTERS: Partial<PathMappingFilterParams> = {
  providers: [],
  kinds: [],
  delivery: [],
};

/** Every filter cleared, the search and "Only differences" included. */
export const NO_PATH_MAPPING_FILTERS: Partial<PathMappingFilterParams> = {
  ...NO_PANEL_FILTERS,
  diff: false,
  search: "",
};

/** Keeps the values of a multi select that the enum knows, so a hand-edited URL cannot add a column. */
function known<T extends string>(options: readonly T[], values: readonly string[]): T[] {
  return options.filter((option: T) => values.includes(option));
}

/**
 * The panel's categories: Provider adds Cursor or Gemini CLI as columns, Kind of
 * source narrows the rows, and How delivered keeps the rows a shown provider gets
 * in a chosen way.
 */
export function pathMappingFilterCategories(
  filters: PathMappingFilterParams,
  onChange: (change: Partial<PathMappingFilterParams>) => void
): FilterCategory[] {
  return [
    {
      key: "providers",
      label: "Provider",
      mode: "multi",
      options: AgentProviderSchema.options.map((provider: AgentProvider) => ({
        value: provider,
        label: PROVIDER_LABELS[provider],
      })),
      value: filters.providers,
      onChange: (value: string[]) =>
        onChange({ providers: known(AgentProviderSchema.options, value) }),
    },
    {
      key: "kinds",
      label: "Kind of source",
      mode: "multi",
      options: SourceKindSchema.options.map((kind: SourceKind) => ({
        value: kind,
        label: SOURCE_KIND_LABELS[kind],
      })),
      value: filters.kinds,
      onChange: (value: string[]) => onChange({ kinds: known(SourceKindSchema.options, value) }),
    },
    {
      key: "delivery",
      label: "How delivered",
      mode: "multi",
      options: ProviderDeliveryMethodSchema.options.map((delivery: ProviderDeliveryMethod) => ({
        value: delivery,
        label: DELIVERY_LABELS[delivery].label,
        hint: DELIVERY_LABELS[delivery].description,
      })),
      value: filters.delivery,
      onChange: (value: string[]) =>
        onChange({ delivery: known(ProviderDeliveryMethodSchema.options, value) }),
    },
  ];
}

export type PathMappingFilterProps = {
  filters: PathMappingFilterParams;
  onChange: (change: Partial<PathMappingFilterParams>) => void;
};

/** The shared filter button and panel of every Kaya list, with the page's three categories. */
export function PathMappingFilterPanel({ filters, onChange }: PathMappingFilterProps) {
  return (
    <FilterPopover
      categories={pathMappingFilterCategories(filters, onChange)}
      onClear={() => onChange(NO_PANEL_FILTERS)}
      labels={FILTER_LABELS}
    />
  );
}

/**
 * "Only differences": keeps the rows where the shown providers get the source
 * differently. Comparing needs two providers, so it is off while one is shown.
 */
export function OnlyDifferencesToggle({
  filters,
  onChange,
  providers,
}: PathMappingFilterProps & { providers: readonly AgentProvider[] }) {
  return (
    <Toggle
      variant="outline"
      pressed={filters.diff}
      onPressedChange={(pressed: boolean) => onChange({ diff: pressed })}
      disabled={!canCompare(providers)}
    >
      Only differences
    </Toggle>
  );
}
