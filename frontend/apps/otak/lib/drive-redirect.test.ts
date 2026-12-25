import { describe, expect, test } from "bun:test";
import { movedToDriveUrl } from "./drive-redirect";

const DRIVE = "https://drive.example.com";
const moved = (address: string) => movedToDriveUrl(new URL(address, "https://otak.example.com"), DRIVE);

describe("movedToDriveUrl", () => {
  test("sends the document screens to the same path in Drive", () => {
    expect(moved("/documents")).toBe(`${DRIVE}/documents`);
    expect(moved("/documents/d-1")).toBe(`${DRIVE}/documents/d-1`);
    expect(moved("/documents/d-1/edit")).toBe(`${DRIVE}/documents/d-1/edit`);
    expect(moved("/templates")).toBe(`${DRIVE}/templates`);
  });

  test("keeps the locale prefix and the query", () => {
    expect(moved("/nl/documents/d-1")).toBe(`${DRIVE}/nl/documents/d-1`);
    expect(moved("/tr/templates?page=2")).toBe(`${DRIVE}/tr/templates?page=2`);
    expect(moved("/documents?relation=r-1&folder=f%202")).toBe(
      `${DRIVE}/documents?relation=r-1&folder=f%202`
    );
  });

  test("leaves the screens Otak still serves", () => {
    expect(moved("/")).toBeNull();
    expect(moved("/nl")).toBeNull();
    expect(moved("/relations/r-1")).toBeNull();
    expect(moved("/mail-templates")).toBeNull();
    expect(moved("/documentsx")).toBeNull();
    expect(moved("/templates-old")).toBeNull();
    expect(moved("/relations/r-1/documents")).toBeNull();
  });
});
