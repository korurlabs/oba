import { describe, expect, test } from "bun:test";
import { movedToAruUrl } from "./aru-redirect";

const ARU = "https://aru.example.com";
const moved = (address: string) => movedToAruUrl(new URL(address, "https://otak.example.com"), ARU);

describe("movedToAruUrl", () => {
  test("sends the document screens to the same path in Aru", () => {
    expect(moved("/documents")).toBe(`${ARU}/documents`);
    expect(moved("/documents/d-1")).toBe(`${ARU}/documents/d-1`);
    expect(moved("/documents/d-1/edit")).toBe(`${ARU}/documents/d-1/edit`);
    expect(moved("/templates")).toBe(`${ARU}/templates`);
  });

  test("keeps the locale prefix and the query", () => {
    expect(moved("/nl/documents/d-1")).toBe(`${ARU}/nl/documents/d-1`);
    expect(moved("/tr/templates?page=2")).toBe(`${ARU}/tr/templates?page=2`);
    expect(moved("/documents?relation=r-1&folder=f%202")).toBe(
      `${ARU}/documents?relation=r-1&folder=f%202`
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
