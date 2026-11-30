import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { PageListItem } from "@/features/pages/schemas";

// A link between pages names a path of slugs; the route turns it into the
// page's own screen. Each redirect and notFound records itself and throws, as
// the real ones do, so the test reads where the route sent the reader.
class Redirected extends Error {
  constructor(readonly target: unknown) {
    super("redirected");
  }
}
class NotFound extends Error {}

let tree: PageListItem[];
let treeError: Error | null;

const actualNavigation = { ...(await import("next/navigation")) };
const actualI18nNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualApi = { ...(await import("@/features/pages/api")) };

mock.module("next/navigation", () => ({
  ...actualNavigation,
  notFound: () => {
    throw new NotFound();
  },
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualI18nNavigation,
  redirect: (target: unknown) => {
    throw new Redirected(target);
  },
}));
mock.module("@/features/pages/api", () => ({
  ...actualApi,
  listPages: async () => {
    if (treeError) throw treeError;
    return { data: tree };
  },
}));

afterAll(() => {
  mock.module("next/navigation", () => actualNavigation);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualI18nNavigation);
  mock.module("@/features/pages/api", () => actualApi);
});

const { default: PagePathPage } = await import("./page");

function page(id: string, path: string, parentId: string | null): PageListItem {
  return {
    id,
    parentId,
    rootId: parentId === null ? null : "r1",
    slug: path.split("/").at(-1) ?? path,
    path,
    position: 0,
    compliance: false,
    titles: {},
    level: null,
  };
}

async function visit(section: string, path: string[]): Promise<unknown> {
  try {
    await PagePathPage({ params: Promise.resolve({ locale: "tr", section, path }) });
  } catch (error) {
    return error;
  }
  return null;
}

beforeEach(() => {
  treeError = null;
  tree = [
    page("r1", "risks", null),
    page("p1", "risks/kayit", "r1"),
    page("p2", "risks/kayit/R-01", "p1"),
  ];
});

describe("page path route", () => {
  test("redirects a known path to the page's screen in the route's locale", async () => {
    const result = await visit("risks", ["kayit", "R-01"]);
    expect(result).toBeInstanceOf(Redirected);
    expect((result as Redirected).target).toEqual({ href: "/pages/p2", locale: "tr" });
  });

  test("answers 404 for a path the caller's tree does not hold", async () => {
    expect(await visit("risks", ["kayit", "R-99"])).toBeInstanceOf(NotFound);
    expect(await visit("policies", ["POL-01"])).toBeInstanceOf(NotFound);
  });

  test("lets a tree that cannot be read reach the error screen instead of a 404", async () => {
    treeError = new Error("network down");
    expect(await visit("risks", ["kayit", "R-01"])).toBe(treeError);
  });
});
