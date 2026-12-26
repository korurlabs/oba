import { describe, expect, test } from "bun:test";
import { File, FileImage, FileSpreadsheet, FileText, Presentation } from "lucide-react";
import {
  documentPageHref,
  fileFamily,
  fileIconFor,
  formatFileSize,
  isEditableInOffice,
} from "./document-file";

describe("fileIconFor", () => {
  test.each([
    ["Offerte.DOCX", FileText],
    ["report.pdf", FileText],
    ["prices.xlsx", FileSpreadsheet],
    ["deck.pptx", Presentation],
    ["logo.png", FileImage],
  ])("%s takes the icon of its family", (name, icon) => {
    expect(fileIconFor(name)).toBe(icon);
  });

  test.each([["notes"], [".gitignore"], ["data.xyz"], [null]])(
    "%s, without a known extension, takes the plain file icon",
    (name) => {
      expect(fileIconFor(name)).toBe(File);
    }
  );
});

describe("formatFileSize", () => {
  test.each([
    [0, "en", "0 B"],
    [512, "en", "512 B"],
    [1024, "en", "1 KB"],
    [48213, "en", "47.1 KB"],
    [48213, "nl", "47,1 KB"],
    [1572864, "en", "1.5 MB"],
    [5 * 1024 ** 4, "en", "5,120 GB"],
  ])("%d bytes in %s read %s", (bytes, locale, text) => {
    expect(formatFileSize(bytes, locale)).toBe(text);
  });
});

describe("isEditableInOffice", () => {
  const MIB = 1024 * 1024;
  const file = (fileName: string | null, fileSize: number | null) => ({
    kind: "FILE" as const,
    fileName,
    fileSize,
  });

  test.each([
    ["Offerte.docx", 48213],
    ["Prices.XLSX", 1024],
    ["limit.docx", 100 * MIB],
  ])("a stored %s of %d bytes opens in the editor", (name, size) => {
    expect(isEditableInOffice(file(name, size))).toBe(true);
  });

  test.each([
    ["legacy.doc", 1024],
    ["legacy.xls", 1024],
    ["deck.pptx", 1024],
    ["report.pdf", 1024],
    ["notes.odt", 1024],
    ["docx", 1024],
    ["too-big.docx", 100 * MIB + 1],
  ])("%s of %d bytes does not", (name, size) => {
    expect(isEditableInOffice(file(name, size))).toBe(false);
  });

  test("a file without a stored name or size does not", () => {
    expect(isEditableInOffice(file(null, 1024))).toBe(false);
    expect(isEditableInOffice(file("a.docx", null))).toBe(false);
  });

  test("an HTML document does not, whatever its file name", () => {
    expect(isEditableInOffice({ kind: "HTML", fileName: "a.docx", fileSize: 1024 })).toBe(false);
  });
});

describe("fileFamily", () => {
  test.each([
    ["FILE", "Contract.PDF", "pdf"],
    ["FILE", "Offer.docx", "text"],
    ["FILE", "prices.csv", "sheet"],
    ["FILE", "photo.png", "other"],
    ["FILE", null, "other"],
    // A document written in the app has no file name.
    ["HTML", null, "text"],
  ] as const)("%s %s belongs to %s", (kind, fileName, family) => {
    expect(fileFamily({ kind, fileName })).toBe(family);
  });
});

describe("documentPageHref", () => {
  const stored = (fileName: string) => ({
    id: "d-1",
    kind: "FILE" as const,
    fileName,
    fileSize: 1024,
  });

  test.each(["Offer.docx", "Prices.xlsx"])("%s opens in the office editor", (fileName) => {
    expect(documentPageHref(stored(fileName))).toBe("/documents/d-1/edit");
  });

  test("a stored file the editor does not open has no page", () => {
    expect(documentPageHref(stored("Scan.pdf"))).toBeNull();
  });

  test("a document written in the app opens its own page", () => {
    const written = { id: "d-1", kind: "HTML" as const, fileName: null, fileSize: null };
    expect(documentPageHref(written)).toBe("/documents/d-1");
  });
});
