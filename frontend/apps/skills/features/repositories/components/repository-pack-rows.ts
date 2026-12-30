import type { useTranslations } from "next-intl";

import { flattenPackTree, ownersOf, packTree } from "@/features/scope/components/owners";
import type { ScopeTranslator } from "@/features/scope/components/scope-source";
import {
  createMountFolderSchema,
  createRepositoryPackUpdateRequestSchema,
  type PackResponse,
  type RepositoryPackEntryResponse,
  type RepositoryPackUpdateRequest,
} from "@/features/scope/schemas";
import { SkillsApiError } from "@/lib/api/errors";

/** The translator of the `repositories` messages, for the row checks built outside a component. */
export type RepositoriesTranslator = ReturnType<typeof useTranslations<"repositories">>;

/** One editable row of a repository's pack list; an empty folder means the repository root. */
export type PackRow = { key: string; packId: string; folder: string };

/** A pack a row may choose, in tree order with its depth for the indent. */
export type PackOption = { id: string; name: string; depth: number };

export type RowsCheck =
  | { ok: true; data: RepositoryPackUpdateRequest }
  | { ok: false; message: string; rowKey: string | null };

/** The required packs of a list: every repository composes them, so the dialog shows them read only. */
export function requiredEntries(
  entries: readonly RepositoryPackEntryResponse[]
): RepositoryPackEntryResponse[] {
  return entries.filter((entry: RepositoryPackEntryResponse) => entry.required);
}

/** The repository's own packs as editable rows, in the server's order. */
export function rowsOf(entries: readonly RepositoryPackEntryResponse[]): PackRow[] {
  return entries
    .filter((entry: RepositoryPackEntryResponse) => !entry.required)
    .map((entry: RepositoryPackEntryResponse) => ({
      key: entry.id,
      packId: entry.id,
      folder: entry.rootPath ?? "",
    }));
}

/**
 * The repository's own packs as rows with `packId` added at the end at the
 * repository root, for a pack that is being added to the repository. A list
 * that already holds the pack, own or required, is returned as it is.
 */
export function rowsWith(
  entries: readonly RepositoryPackEntryResponse[],
  packId: string
): PackRow[] {
  const rows = rowsOf(entries);
  if (entries.some((entry: RepositoryPackEntryResponse) => entry.id === packId)) return rows;
  return [...rows, { key: `add-${packId}`, packId, folder: "" }];
}

/**
 * The packs a row may choose: every pack but the required ones, which every
 * repository composes already, and those another row holds, since a
 * repository uses a pack once.
 */
export function packOptions(
  packs: readonly PackResponse[],
  rows: readonly PackRow[],
  rowKey: string
): PackOption[] {
  const taken = new Set(
    rows.filter((row: PackRow) => row.key !== rowKey).map((row: PackRow) => row.packId)
  );
  return flattenPackTree(packTree(ownersOf(packs, [])))
    .filter(({ owner }) => !owner.required && !taken.has(owner.id))
    .map(({ owner, depth }) => ({ id: owner.id, name: owner.name, depth }));
}

function inside(folder: string, other: string): boolean {
  return folder.startsWith(`${other}/`);
}

/**
 * Checks the rows as the server does, so the dialog names the row at fault
 * before the save: a pack in every row, each folder valid, no folder given
 * twice or lying inside another. The server checks the same and more (a
 * mounted pack that another used pack inherits, a rule not scoped to its
 * folder), so its refusal is shown too.
 */
export function checkRows(
  t: RepositoriesTranslator,
  tScope: ScopeTranslator,
  rows: readonly PackRow[]
): RowsCheck {
  const folders: { key: string; folder: string }[] = [];
  for (const row of rows) {
    if (row.packId === "") {
      return { ok: false, message: t("rows.packMissing"), rowKey: row.key };
    }
    const typed = row.folder.trim();
    if (typed === "") continue;
    const parsed = createMountFolderSchema(tScope).safeParse(typed);
    if (!parsed.success) {
      return {
        ok: false,
        message: parsed.error.issues[0]?.message ?? t("rows.checkFolder"),
        rowKey: row.key,
      };
    }
    const clash = folders.find(
      (other) =>
        other.folder === parsed.data ||
        inside(parsed.data, other.folder) ||
        inside(other.folder, parsed.data)
    );
    if (clash) {
      return {
        ok: false,
        message:
          clash.folder === parsed.data
            ? t("rows.folderTwice", { folder: parsed.data })
            : t("rows.foldersNested", { first: clash.folder, second: parsed.data }),
        rowKey: row.key,
      };
    }
    folders.push({ key: row.key, folder: parsed.data });
  }
  const parsed = createRepositoryPackUpdateRequestSchema(tScope).safeParse({
    packs: rows.map((row: PackRow) => ({
      packId: row.packId,
      rootPath: row.folder.trim() === "" ? null : row.folder.trim(),
    })),
  });
  if (!parsed.success) {
    return {
      ok: false,
      message: parsed.error.issues[0]?.message ?? t("rows.checkValues"),
      rowKey: null,
    };
  }
  return { ok: true, data: parsed.data };
}

/**
 * The row a server refusal points at, so the dialog marks it: the folder of
 * an unscoped mount rule (SKL_CFG_034 `folder`), or the folder a refused
 * mount names in its reason (SKL_CFG_026 `rootPath`); null when none does.
 */
export function refusedRowKey(error: unknown, rows: readonly PackRow[]): string | null {
  if (!(error instanceof SkillsApiError)) return null;
  const mounted = rows.filter((row: PackRow) => row.folder.trim() !== "");
  if (error.code === "SKL_CFG_034") {
    const folder = error.errorValues.folder;
    return mounted.find((row: PackRow) => row.folder.trim() === folder)?.key ?? null;
  }
  if (error.code === "SKL_CFG_026") {
    const reason = error.errorValues.rootPath;
    if (typeof reason !== "string") return null;
    const named = mounted
      .filter((row: PackRow) => reason.includes(row.folder.trim()))
      .sort(
        (left: PackRow, right: PackRow) => right.folder.trim().length - left.folder.trim().length
      );
    return named[0]?.key ?? null;
  }
  return null;
}
