"use client";

import { FilterPopover, type FilterCategory } from "@oba/ui/sky/filter-popover";
import { Toggle } from "@oba/ui/sky/toggle";
import { FILTER_LABELS } from "@/components/common/list-parts";

import type { PathMappingFilterParams } from "../hooks/use-path-mapping-filter-params";
import {
  AgentToolSchema,
  SourceKindSchema,
  ToolDeliverySchema,
  type AgentTool,
  type SourceKind,
  type ToolDelivery,
} from "../schemas";
import { canCompare } from "./tool-comparison";
import { DELIVERY_LABELS, SOURCE_KIND_LABELS, TOOL_LABELS } from "./tool-labels";

/**
 * The values of the panel's three categories cleared; the search and "Only
 * differences" sit outside it. Each is its default, which leaves the URL.
 */
export const NO_PANEL_FILTERS: Partial<PathMappingFilterParams> = {
  tools: [],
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
 * The panel's categories: Tool adds Cursor or Gemini CLI as columns, Kind of
 * source narrows the rows, and How delivered keeps the rows a shown tool gets
 * in a chosen way.
 */
export function pathMappingFilterCategories(
  filters: PathMappingFilterParams,
  onChange: (change: Partial<PathMappingFilterParams>) => void
): FilterCategory[] {
  return [
    {
      key: "tools",
      label: "Tool",
      mode: "multi",
      options: AgentToolSchema.options.map((tool: AgentTool) => ({
        value: tool,
        label: TOOL_LABELS[tool],
      })),
      value: filters.tools,
      onChange: (value: string[]) => onChange({ tools: known(AgentToolSchema.options, value) }),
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
      options: ToolDeliverySchema.options.map((delivery: ToolDelivery) => ({
        value: delivery,
        label: DELIVERY_LABELS[delivery].label,
        hint: DELIVERY_LABELS[delivery].description,
      })),
      value: filters.delivery,
      onChange: (value: string[]) =>
        onChange({ delivery: known(ToolDeliverySchema.options, value) }),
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
 * "Only differences": keeps the rows where the shown tools get the source
 * differently. Comparing needs two tools, so it is off while one is shown.
 */
export function OnlyDifferencesToggle({
  filters,
  onChange,
  tools,
}: PathMappingFilterProps & { tools: readonly AgentTool[] }) {
  return (
    <Toggle
      variant="outline"
      pressed={filters.diff}
      onPressedChange={(pressed: boolean) => onChange({ diff: pressed })}
      disabled={!canCompare(tools)}
    >
      Only differences
    </Toggle>
  );
}
