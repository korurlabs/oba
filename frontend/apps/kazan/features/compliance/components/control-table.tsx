"use client";

import { useCallback, useMemo } from "react";
import { useTranslations } from "next-intl";
import { SenseyTable } from "@oba/shared/components/sensey-table";
import { useControlColumns, type ControlTableRow } from "../hooks/use-control-columns";
import type { ControlListResponse, ControlOutcome, ControlStatus } from "../schemas";
import type { ControlGroup } from "./control-list";

const HEADER_ID_PREFIX = "category:";

/**
 * One heading row per category, holding that category's controls as its child
 * rows. The heading copies its first control's fields, so a column sort orders
 * the categories by the same value as their controls and never scatters a
 * heading away from its controls.
 */
export function toControlTableRows(groups: ControlGroup[]): ControlTableRow[] {
  return groups.flatMap(({ category, controls }) => {
    const [first] = controls;
    if (!first) return [];
    return [{ ...first, id: `${HEADER_ID_PREFIX}${category ?? "NONE"}`, groupControls: controls }];
  });
}

function isCategoryHeading(row: ControlTableRow): boolean {
  return row.groupControls !== undefined;
}

interface ControlTableProps {
  groups: ControlGroup[];
  isLoading: boolean;
  canManage: boolean;
  savingControlIds: ReadonlySet<string>;
  onEdit: (control: ControlListResponse) => void;
  onDelete: (control: ControlListResponse) => void;
  onOutcomeChange: (control: ControlListResponse, outcome: ControlOutcome) => void;
  onStatusChange: (control: ControlListResponse, status: ControlStatus) => void;
}

/**
 * The controls as one long table, a row per control under a heading row per
 * category, in the order of the cards view. The page scrolls rather than the
 * table, so every row is in the document and the browser's find works.
 */
export function ControlTable({
  groups,
  isLoading,
  canManage,
  savingControlIds,
  onEdit,
  onDelete,
  onOutcomeChange,
  onStatusChange,
}: ControlTableProps) {
  const t = useTranslations("compliance");
  const columns = useControlColumns({
    canManage,
    onEdit,
    onDelete,
    onOutcomeChange,
    onStatusChange,
    savingControlIds,
  });
  const rows = useMemo(() => toControlTableRows(groups), [groups]);
  const renderCategoryHeading = useCallback(
    (row: ControlTableRow) => (
      <span className="text-sm font-semibold">
        {t(`categories.${row.groupControls?.[0]?.category ?? "NONE"}`)}
      </span>
    ),
    [t]
  );

  return (
    <SenseyTable<ControlTableRow>
      columns={columns}
      data={rows}
      hierarchyKey="groupControls"
      isRowStatic={isCategoryHeading}
      renderStaticRow={renderCategoryHeading}
      isLoading={isLoading}
      virtualized={false}
      getRowId={(row) => row.id}
    />
  );
}
