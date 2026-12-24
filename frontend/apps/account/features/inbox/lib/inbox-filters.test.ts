import { describe, expect, test } from "bun:test";
import { loadInboxFilterParams, toInboxQuery } from "./inbox-filters";

const queryOf = (search: string) => toInboxQuery(loadInboxFilterParams(search));

describe("toInboxQuery", () => {
  test("an empty URL lists the first page, 25 rows, read and unread", () => {
    expect(queryOf("")).toStrictEqual({ page: 1, amount: 25 });
  });

  test("the unread filter and the page are read from the URL", () => {
    expect(queryOf("?unread=true&page=2")).toStrictEqual({ page: 2, amount: 25, unread: true });
  });

  test.each(["?unread=false", "?unread=abc", "?unread="])(
    "%s sends no unread filter, so the list never narrows to read rows",
    (search) => {
      expect(queryOf(search)).not.toHaveProperty("unread");
    }
  );

  test.each(["?page=0", "?page=-4", "?page=abc", "?page="])("%s lists the first page", (search) => {
    expect(queryOf(search).page).toBe(1);
  });

  test("a page the server cannot read is capped", () => {
    expect(queryOf("?page=1000000").page).toBe(1_000_000);
    expect(queryOf("?page=1000001").page).toBe(1_000_000);
    expect(queryOf("?page=99999999999999999999").page).toBe(1_000_000);
  });
});
