import { describe, expect, test } from "bun:test";
import { PICKER_SIZE } from "@oba/shared/features/documents/schemas";
import { relationPickerQuery } from "./picker-queries";

describe("relationPickerQuery", () => {
  test("an empty search asks for the first relations", () => {
    expect(relationPickerQuery("  ")).toEqual({ page: 1, amount: PICKER_SIZE });
  });

  test("a search is trimmed", () => {
    expect(relationPickerQuery(" acme ")).toEqual({ search: "acme", page: 1, amount: PICKER_SIZE });
  });
});
