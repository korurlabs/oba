import { describe, expect, test } from "bun:test";
import type { PageDetail } from "../schemas";
import { leavesPage } from "./use-leave-guard";
import { changeDraft } from "./use-page-draft";

const page = (version: number, title = "Backups", body = "Every night"): PageDetail => ({
  id: "page",
  parentId: null,
  rootId: null,
  slug: "backups",
  path: "backups",
  compliance: false,
  version,
  level: "EDIT",
  updatedAt: "2026-11-20T10:00:00Z",
  translations: [
    { locale: "EN", title, body, updatedAt: "2026-11-20T10:00:00Z", updatedByName: null },
  ],
});

describe("changeDraft", () => {
  test("starts from the stored text and ends when it is back", () => {
    const draft = changeDraft(null, page(1), "EN", { body: "Every hour" });
    expect(draft).toEqual({ locale: "EN", version: 1, title: "Backups", body: "Every hour" });
    expect(changeDraft(draft, page(1), "EN", { body: "Every night" })).toBeNull();
  });

  test("keeps the version it started from when the page refreshes meanwhile", () => {
    const draft = changeDraft(null, page(1), "EN", { body: "Every hour" });
    const later = changeDraft(draft, page(2, "Backups", "Theirs"), "EN", { title: "Copies" });
    expect(later).toEqual({ locale: "EN", version: 1, title: "Copies", body: "Every hour" });
  });

  test("starts empty in a language the page does not have", () => {
    const draft = changeDraft(null, page(1), "TR", { title: "Yedekler" });
    expect(draft).toEqual({ locale: "TR", version: 1, title: "Yedekler", body: "" });
  });
});

describe("leavesPage", () => {
  const click = { button: 0, metaKey: false, ctrlKey: false, shiftKey: false, altKey: false };

  test("a plain click on a link in this tab does", () => {
    expect(leavesPage(click, { target: "" })).toBe(true);
    expect(leavesPage(click, { target: "_self" })).toBe(true);
  });

  test("a new tab or window does not", () => {
    expect(leavesPage(click, { target: "_blank" })).toBe(false);
    expect(leavesPage({ ...click, ctrlKey: true }, { target: "" })).toBe(false);
    expect(leavesPage({ ...click, metaKey: true }, { target: "" })).toBe(false);
    expect(leavesPage({ ...click, button: 1 }, { target: "" })).toBe(false);
  });
});
