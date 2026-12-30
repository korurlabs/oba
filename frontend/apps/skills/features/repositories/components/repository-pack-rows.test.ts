import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import type { PackResponse, RepositoryPackEntryResponse } from "@/features/scope/schemas";
import { SkillsApiError } from "@/lib/api/errors";
import en from "@/locales/en.json";

import {
  checkRows,
  packOptions,
  refusedRowKey,
  requiredEntries,
  rowsOf,
  rowsWith,
  type PackRow,
} from "./repository-pack-rows";

// The real English messages, typed as the app's provider types them, so each
// refusal is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "repositories" });
const tScope = createTranslator({ locale: "en", messages, namespace: "scope" });

function pack(id: string, parentPackId: string | null = null, required = false): PackResponse {
  return {
    id,
    name: id,
    parentPackId,
    required,
    mountPaths: [],
    createdAt: "2026-10-28T00:00:00Z",
  };
}

function entry(id: string, rootPath: string | null, required = false): RepositoryPackEntryResponse {
  return { id, name: id, required, rootPath, createdAt: "2026-10-28T00:00:00Z" };
}

function row(key: string, packId: string, folder = ""): PackRow {
  return { key, packId, folder };
}

describe("rows of a repository's pack list", () => {
  test("required packs stay read only; the own packs become rows with their folder", () => {
    const entries = [
      entry("guard", null, true),
      entry("village", null),
      entry("kagi", "projects/kagi"),
    ];
    expect(requiredEntries(entries).map((e) => e.id)).toEqual(["guard"]);
    expect(rowsOf(entries)).toEqual([
      row("village", "village", ""),
      row("kagi", "kagi", "projects/kagi"),
    ]);
  });

  test("a row offers the tree in order without required packs or those of other rows", () => {
    const packs = [
      pack("org"),
      pack("village", "org"),
      pack("kagi", "village"),
      pack("guard", null, true),
    ];
    const rows = [row("a", "village"), row("b", "")];
    expect(packOptions(packs, rows, "b")).toEqual([
      { id: "org", name: "org", depth: 0 },
      { id: "kagi", name: "kagi", depth: 2 },
    ]);
    expect(packOptions(packs, rows, "a").map((option) => option.id)).toEqual([
      "org",
      "village",
      "kagi",
    ]);
  });
});

describe("checkRows", () => {
  /** The rows become the request body in their order, a blank folder as the repository root. */
  test("an empty folder is the repository root, a folder mounts the pack", () => {
    expect(
      checkRows(t, tScope, [row("a", "village"), row("b", "kagi", " projects/kagi ")])
    ).toEqual({
      ok: true,
      data: {
        packs: [
          { packId: "village", rootPath: null },
          { packId: "kagi", rootPath: "projects/kagi" },
        ],
      },
    });
  });

  /** A row left without a pack is marked before anything is sent. */
  test("a row without a pack is named", () => {
    expect(checkRows(t, tScope, [row("a", "village"), row("b", "")])).toMatchObject({
      ok: false,
      rowKey: "b",
    });
  });

  /** A folder the server would refuse is marked on its own row, with the reason from the folder check. */
  test("an invalid or reserved folder is refused on its row", () => {
    expect(checkRows(t, tScope, [row("a", "kagi", "../kagi")])).toMatchObject({
      ok: false,
      rowKey: "a",
    });
    const reserved = checkRows(t, tScope, [row("a", "kagi", ".agents/kagi")]);
    expect(reserved).toMatchObject({ ok: false, rowKey: "a" });
    expect(checkRows(t, tScope, [row("a", "kagi", "docs/kagi")])).toMatchObject({
      ok: false,
      message:
        "The folder cannot start with .agents, .claude or docs, the folders of the delivered config.",
    });
  });

  /** Overlapping folders are named in the locale text and marked on the row that adds the overlap. */
  test("a folder given twice or inside another is refused on the later row", () => {
    expect(
      checkRows(t, tScope, [row("a", "kagi", "projects/kagi"), row("b", "kazan", "projects/kagi")])
    ).toEqual({
      ok: false,
      message: "The folder projects/kagi is given twice.",
      rowKey: "b",
    });
    expect(
      checkRows(t, tScope, [row("a", "kagi", "projects"), row("b", "kazan", "projects/kazan")])
    ).toEqual({
      ok: false,
      message: "The folders projects and projects/kazan lie inside one another.",
      rowKey: "b",
    });
    expect(
      checkRows(t, tScope, [row("a", "kagi", "projects/kagi"), row("b", "kazan", "projects/kagi2")])
    ).toMatchObject({
      ok: true,
    });
  });
});

describe("refusedRowKey", () => {
  const rows = [
    row("a", "village"),
    row("b", "kagi", "projects/kagi"),
    row("c", "kazan", "projects/kazan"),
  ];

  test("SKL_CFG_034 marks the row of the rule's folder", () => {
    const error = new SkillsApiError("refused", 422, "SKL_CFG_034", {
      rule: ".agents/rules/kagi/api.md",
      folder: "projects/kagi",
      pack: "kagi",
    });
    expect(refusedRowKey(error, rows)).toBe("b");
  });

  test("SKL_CFG_026 marks the row whose folder its reason names", () => {
    const error = new SkillsApiError("refused", 422, "SKL_CFG_026", {
      rootPath: "The folder projects/kazan lies inside or around projects",
    });
    expect(refusedRowKey(error, rows)).toBe("c");
  });

  test("other refusals mark no row", () => {
    expect(refusedRowKey(new SkillsApiError("refused", 409, "SKL_CFG_033", {}), rows)).toBeNull();
    expect(refusedRowKey(new Error("offline"), rows)).toBeNull();
  });
});

describe("rowsWith", () => {
  const entries = [
    entry("guard", null, true),
    entry("village", null),
    entry("kagi", "projects/kagi"),
  ];

  test("adds the pack at the end at the repository root and drops the required packs", () => {
    expect(rowsWith(entries, "docs")).toEqual([
      row("village", "village"),
      row("kagi", "kagi", "projects/kagi"),
      row("add-docs", "docs"),
    ]);
  });

  test("a pack the list holds, own or required, is not added again", () => {
    expect(rowsWith(entries, "kagi")).toEqual(rowsOf(entries));
    expect(rowsWith(entries, "guard")).toEqual(rowsOf(entries));
  });
});
