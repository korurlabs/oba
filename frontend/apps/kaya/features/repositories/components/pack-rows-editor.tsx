"use client";

import { Plus, X } from "lucide-react";

import { Button } from "@oba/ui/sky/button";
import { Input, NativeSelect } from "@oba/ui/sky/field";
import { PACK_LIMITS, type PackResponse } from "@/features/scope/schemas";

import { packOptions, type PackOption, type PackRow } from "./repository-pack-rows";

/** Indents a child pack under its parent; a native option holds text only. */
const LEVEL_INDENT = "    ";

/** Counts the rows added in this page session, so each new row gets its own key. */
let nextRowKey = 0;

/**
 * Gives a row the owner just added a key no other row has, such as `new-3`.
 * React needs it to tell the rows apart, and a refusal uses it to mark one row.
 */
function createUniqueKeyForNewPackRow(): string {
  nextRowKey += 1;
  return `new-${nextRowKey}`;
}

function PackRowFields({
  row,
  options,
  invalid,
  disabled,
  onChange,
  onRemove,
}: {
  row: PackRow;
  options: readonly PackOption[];
  invalid: boolean;
  disabled: boolean;
  onChange: (next: PackRow) => void;
  onRemove: () => void;
}) {
  return (
    <li className="flex items-start gap-2">
      <NativeSelect
        aria-label="Pack"
        className="w-44 shrink-0 font-mono"
        value={row.packId}
        disabled={disabled}
        aria-invalid={invalid && row.packId === "" ? true : undefined}
        onChange={(event) => onChange({ ...row, packId: event.target.value })}
      >
        <option value="">Choose a pack</option>
        {options.map((option: PackOption) => (
          <option key={option.id} value={option.id}>
            {`${LEVEL_INDENT.repeat(option.depth)}${option.name}`}
          </option>
        ))}
      </NativeSelect>
      <Input
        aria-label="Mount folder"
        placeholder="Repository root"
        className="font-mono"
        value={row.folder}
        maxLength={PACK_LIMITS.rootMax}
        disabled={disabled}
        aria-invalid={invalid ? true : undefined}
        onChange={(event) => onChange({ ...row, folder: event.target.value })}
      />
      <Button
        type="button"
        variant="ghost"
        size="icon"
        aria-label="Remove the pack"
        disabled={disabled}
        onClick={onRemove}
      >
        <X aria-hidden />
      </Button>
    </li>
  );
}

/**
 * The editable list of a repository's own packs, each at the repository
 * root or mounted in a folder. The connect dialog and the packs dialog both
 * use it, so a pack list is chosen the same way when a repository is
 * connected and when its list changes later. The caller holds the rows and
 * checks them before sending; `invalidRowKey` marks the row a refusal names.
 *
 * Example: the owner adds two rows, pack korur with an empty folder (the
 * repository root) and pack backend-java with folder services/api. Each
 * change calls `onChange` with the whole new list:
 * `[{ key: "new-1", packId: <korur id>, folder: "" }, { key: "new-2", packId: <backend-java id>, folder: "services/api" }]`.
 */
export function PackRowsEditor({
  packs,
  rows,
  invalidRowKey,
  disabled,
  onChange,
}: {
  packs: readonly PackResponse[];
  rows: readonly PackRow[];
  invalidRowKey: string | null;
  disabled: boolean;
  onChange: (next: PackRow[]) => void;
}) {
  return (
    <>
      {rows.length === 0 ? (
        <p className="text-muted-foreground text-sm">The repository uses no pack of its own.</p>
      ) : (
        <ul className="flex flex-col gap-2" aria-label="Packs of the repository">
          {rows.map((row: PackRow) => (
            <PackRowFields
              key={row.key}
              row={row}
              options={packOptions(packs, rows, row.key)}
              invalid={invalidRowKey === row.key}
              disabled={disabled}
              onChange={(next: PackRow) =>
                onChange(rows.map((other: PackRow) => (other.key === row.key ? next : other)))
              }
              onRemove={() => onChange(rows.filter((other: PackRow) => other.key !== row.key))}
            />
          ))}
        </ul>
      )}
      <Button
        type="button"
        variant="outline"
        size="sm"
        className="w-fit"
        disabled={disabled || rows.length >= PACK_LIMITS.repositoryPacksMax}
        onClick={() =>
          onChange([...rows, { key: createUniqueKeyForNewPackRow(), packId: "", folder: "" }])
        }
      >
        <Plus aria-hidden />
        Add pack
      </Button>
      <p className="text-muted-foreground text-xs">
        Leave the folder empty to use a pack at the repository root. A folder such as projects/kagi
        mounts the pack there: its AGENTS.md lands in that folder and its rules must be scoped to
        it.
      </p>
    </>
  );
}
