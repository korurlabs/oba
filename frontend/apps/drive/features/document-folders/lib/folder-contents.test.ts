import { describe, expect, test } from "bun:test";
import { createTranslator } from "next-intl";
import en from "@/locales/en.json";
import { folderContentsText } from "./folder-contents";

const t = createTranslator({ locale: "en", messages: en, namespace: "documents" });
// The real English messages, so the plural forms are checked as the page shows them.
const translate = t as unknown as (key: string, values?: Record<string, number>) => string;
const text = (folders: number, documents: number) =>
  folderContentsText(folders, documents, translate);

describe("folderContentsText", () => {
  test("a folder that holds only folders counts its folders, not 'No documents'", () => {
    expect(text(12, 0)).toBe("12 folders");
    expect(text(1, 0)).toBe("1 folder");
  });

  test("a folder that holds only documents counts its documents", () => {
    expect(text(0, 5)).toBe("5 documents");
    expect(text(0, 1)).toBe("1 document");
  });

  test("a folder that holds both names both", () => {
    expect(text(3, 5)).toBe("3 folders, 5 documents");
  });

  test("only a folder without folders or documents reads as empty", () => {
    expect(text(0, 0)).toBe("Empty");
  });
});
