import { describe, expect, test } from "bun:test";
import { fillsShell } from "./app-shell";

describe("fillsShell", () => {
  test("the library and the office editor of a document fill the shell", () => {
    expect(fillsShell("/documents")).toBe(true);
    expect(fillsShell("/documents/3f2a/edit")).toBe(true);
  });

  test("other pages scroll inside the shell", () => {
    expect(fillsShell("/documents/3f2a")).toBe(false);
    expect(fillsShell("/documents/3f2a/edit/more")).toBe(false);
  });
});
