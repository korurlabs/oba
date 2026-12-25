import { describe, expect, test } from "bun:test";
import { fillsShell } from "./app-shell";

describe("fillsShell", () => {
  test("the office editor of a document fills the shell", () => {
    expect(fillsShell("/documents/3f2a/edit")).toBe(true);
  });

  test("other pages keep the centred column", () => {
    expect(fillsShell("/documents/3f2a")).toBe(false);
    expect(fillsShell("/documents")).toBe(false);
    expect(fillsShell("/documents/3f2a/edit/more")).toBe(false);
  });
});
