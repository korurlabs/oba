import { describe, expect, test } from "bun:test";
import { fillsShell } from "./app-shell";

describe("fillsShell", () => {
  test("the library, the templates, a new document and the office editor fill the shell", () => {
    expect(fillsShell("/documents")).toBe(true);
    expect(fillsShell("/templates")).toBe(true);
    expect(fillsShell("/documents/new")).toBe(true);
    expect(fillsShell("/documents/3f2a/edit")).toBe(true);
  });

  test("other pages scroll inside the shell", () => {
    expect(fillsShell("/documents/3f2a")).toBe(false);
    expect(fillsShell("/documents/3f2a/edit/more")).toBe(false);
  });
});
