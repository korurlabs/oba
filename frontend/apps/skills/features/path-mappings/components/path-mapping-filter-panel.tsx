"use client";

import { useTranslations } from "next-intl";

import { FilterPopover, type FilterCategory } from "@oba/ui/sky/filter-popover";
import { Toggle } from "@oba/ui/sky/toggle";
import { filterLabels } from "@/components/common/list-parts";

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
import { PROVIDER_LABELS } from "./provider-labels";

/** The translator of the `pathMappings` messages, for the panel's categories built outside a component. */
export type PathMappingsTranslator = ReturnType<typeof useTranslations<"pathMappings">>;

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
  t: PathMappingsTranslator,
  filters: PathMappingFilterParams,
  onChange: (change: Partial<PathMappingFilterParams>) => void
): FilterCategory[] {
  return [
    {
      key: "providers",
      label: t("filters.provider"),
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
      label: t("filters.kind"),
      mode: "multi",
      options: SourceKindSchema.options.map((kind: SourceKind) => ({
        value: kind,
        label: t(`sourceKinds.${kind}`),
      })),
      value: filters.kinds,
      onChange: (value: string[]) => onChange({ kinds: known(SourceKindSchema.options, value) }),
    },
    {
      key: "delivery",
      label: t("filters.delivery"),
      mode: "multi",
      options: ProviderDeliveryMethodSchema.options.map((delivery: ProviderDeliveryMethod) => ({
        value: delivery,
        label: t(`delivery.${delivery}.label`),
        hint: t(`delivery.${delivery}.description`),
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

/** The shared filter button and panel of every Skills list, with the page's three categories. */
export function PathMappingFilterPanel({ filters, onChange }: PathMappingFilterProps) {
  const t = useTranslations("pathMappings");
  const tList = useTranslations("listParts");
  return (
    <FilterPopover
      categories={pathMappingFilterCategories(t, filters, onChange)}
      onClear={() => onChange(NO_PANEL_FILTERS)}
      labels={filterLabels(tList)}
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
  const t = useTranslations("pathMappings.filters");
  return (
    <Toggle
      variant="outline"
      pressed={filters.diff}
      onPressedChange={(pressed: boolean) => onChange({ diff: pressed })}
      disabled={!canCompare(providers)}
    >
      {t("onlyDifferences")}
    </Toggle>
  );
}
