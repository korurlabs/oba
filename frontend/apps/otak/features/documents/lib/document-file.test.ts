import { describe, expect, test } from "bun:test";
import { File, FileImage, FileSpreadsheet, FileText, Presentation } from "lucide-react";
import { fileIconFor, formatFileSize } from "./document-file";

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
