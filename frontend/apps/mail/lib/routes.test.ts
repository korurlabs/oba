import { describe, expect, test } from "bun:test";
import { mailViewOf, newMailPath } from "./routes";

describe("mailViewOf", () => {
  test("names the folder or shared mailbox of a list page", () => {
    expect(mailViewOf("/archive")).toBe("archive");
    expect(mailViewOf("/sales")).toBe("sales");
  });

  test("is null on a page without a mail list", () => {
    expect(mailViewOf("/calendar")).toBeNull();
    expect(mailViewOf("/")).toBeNull();
  });
});

describe("newMailPath", () => {
  test("keeps the list in view and falls back to the inbox", () => {
    expect(newMailPath("/sent")).toBe("/sent?compose=new");
    expect(newMailPath("/calendar")).toBe("/inbox?compose=new");
  });
});
