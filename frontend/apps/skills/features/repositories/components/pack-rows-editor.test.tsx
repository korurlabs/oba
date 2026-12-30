import { afterEach, describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";

import sharedMessages from "@oba/shared/locales/en";

import { PACK_LIMITS, type PackResponse } from "@/features/scope/schemas";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import appMessages from "@/locales/en.json";

import { PackRowsEditor } from "./pack-rows-editor";
import type { PackRow } from "./repository-pack-rows";

const pack = (id: string, name: string, required = false): PackResponse => ({
  id,
  name,
  required,
  mountPaths: [],
  createdAt: "2026-01-01T00:00:00Z",
});
const PACKS = [pack("p-req", "acme", true), pack("p-1", "korur"), pack("p-2", "kagi")];

const messages = { ...sharedMessages, ...appMessages };

/** The node inside the app's real English messages, as its provider gives them. */
function intl(node: ReactElement): ReactElement {
  return (
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

let changes: PackRow[][] = [];
const editor = (rows: PackRow[], invalidRowKey: string | null = null, disabled = false) =>
  intl(
    <PackRowsEditor
      packs={PACKS}
      rows={rows}
      invalidRowKey={invalidRowKey}
      disabled={disabled}
      onChange={(next: PackRow[]) => changes.push(next)}
    />
  );

afterEach(async () => {
  changes = [];
  await cleanup();
});

describe("PackRowsEditor", () => {
  test("with no rows it says the repository uses no pack and keeps the folder hint", async () => {
    const screen = await renderLive(editor([]));
    expect(screen.text()).toContain("The repository uses no pack of its own.");
    expect(screen.text()).toContain("Leave the folder empty to use a pack at the repository root.");
  });

  test("Add pack appends an empty row with a new key", async () => {
    const rows: PackRow[] = [{ key: "r-1", packId: "p-1", folder: "" }];
    const screen = await renderLive(editor(rows));
    await screen.byText("Add pack")?.click();
    expect(changes).toHaveLength(1);
    expect(changes[0]?.slice(0, 1)).toEqual(rows);
    expect(changes[0]?.[1]).toMatchObject({ packId: "", folder: "" });
    expect(changes[0]?.[1]?.key).not.toBe("r-1");
  });

  test("the pack choices leave out required packs and packs another row chose", async () => {
    const rows: PackRow[] = [
      { key: "r-1", packId: "p-1", folder: "" },
      { key: "r-2", packId: "", folder: "" },
    ];
    const screen = await renderLive(editor(rows));
    const selects = screen.byTag("select");
    expect(selects).toHaveLength(2);
    expect(selects[1]?.text).toContain("kagi");
    expect(selects[1]?.text).not.toContain("korur");
    expect(selects[1]?.text).not.toContain("acme");
  });

  test("changing a row's pack or folder reports the whole list with only that row changed", async () => {
    const first: PackRow = { key: "r-1", packId: "p-1", folder: "" };
    const second: PackRow = { key: "r-2", packId: "p-2", folder: "" };
    const rows: PackRow[] = [first, second];
    const screen = await renderLive(editor(rows));
    await screen.byAttribute("aria-label", "Mount folder")[1]?.change("projects/kagi");
    expect(changes[0]).toEqual([first, { ...second, folder: "projects/kagi" }]);
  });

  test("removing a row reports the list without it", async () => {
    const first: PackRow = { key: "r-1", packId: "p-1", folder: "" };
    const second: PackRow = { key: "r-2", packId: "p-2", folder: "" };
    const rows: PackRow[] = [first, second];
    const screen = await renderLive(editor(rows));
    await screen.byAttribute("aria-label", "Remove the pack")[0]?.click();
    expect(changes[0]).toEqual([second]);
  });

  test("the invalid row key marks only that row's folder", async () => {
    const rows: PackRow[] = [
      { key: "r-1", packId: "p-1", folder: "a" },
      { key: "r-2", packId: "p-2", folder: "b" },
    ];
    const screen = await renderLive(editor(rows, "r-2"));
    const folders = screen.byAttribute("aria-label", "Mount folder");
    expect(folders.map((field) => field.attribute("aria-invalid"))).toEqual([null, "true"]);
  });

  test("disabled disables every control", async () => {
    const rows: PackRow[] = [{ key: "r-1", packId: "p-1", folder: "" }];
    const screen = await renderLive(editor(rows, null, true));
    expect(screen.byText("Add pack")?.disabled).toBe(true);
    expect(screen.byTag("select")[0]?.disabled).toBe(true);
    expect(screen.byAttribute("aria-label", "Mount folder")[0]?.disabled).toBe(true);
    expect(screen.byAttribute("aria-label", "Remove the pack")[0]?.disabled).toBe(true);
  });

  test("Add pack is disabled at the pack limit", async () => {
    const rows: PackRow[] = Array.from(
      { length: PACK_LIMITS.repositoryPacksMax },
      (_unused: unknown, index: number) => ({ key: `r-${index}`, packId: "", folder: "" })
    );
    const screen = await renderLive(editor(rows));
    expect(screen.byText("Add pack")?.disabled).toBe(true);
  });
});
