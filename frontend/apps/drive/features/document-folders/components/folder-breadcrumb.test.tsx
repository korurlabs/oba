import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import type { DocumentFolder } from "../schemas";

// The translator prints its key and the link renders a plain anchor, so the
// trail is read from the markup.

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualIntl = { ...(await import("next-intl")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ href, children }: { href: string; children: ReactNode }) => (
    <a href={href}>{children}</a>
  ),
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { FolderBreadcrumb } = await import("./folder-breadcrumb");

function folder(id: string, name: string, parentId: string | null): DocumentFolder {
  return {
    id,
    parentId,
    name,
    documentCount: 0,
    updatedBy: { id: "user-1", displayName: "Merthan Tukus" },
    updatedAt: "2026-12-01T09:00:00Z",
  };
}

const FOLDERS = [
  folder("f-b", "B", "f-a"),
  folder("f-a", "A", null),
  folder("f-other", "Other", null),
];

/** The links of the trail as label and href, in order. */
function links(html: string): [string, string][] {
  return [...html.matchAll(/<a href="([^"]*)">([^<]*)<\/a>/g)].map((match) => [
    match[2] ?? "",
    match[1] ?? "",
  ]);
}

/** The label of the last, unlinked crumb. */
function page(html: string): string | null {
  return /aria-current="page"[^>]*>([^<]*)</.exec(html)?.[1] ?? null;
}

describe("FolderBreadcrumb", () => {
  test("at the root the trail is the library alone, unlinked", () => {
    const html = renderToStaticMarkup(<FolderBreadcrumb folders={FOLDERS} folderId={null} />);

    expect(html).toContain('aria-label="folders.breadcrumb"');
    expect(links(html)).toEqual([]);
    expect(page(html)).toBe("title");
  });

  test("a nested folder links the root and every ancestor, and ends in the folder", () => {
    const html = renderToStaticMarkup(<FolderBreadcrumb folders={FOLDERS} folderId="f-b" />);

    expect(links(html)).toEqual([
      ["title", "/documents"],
      ["A", "/documents?folder=f-a"],
    ]);
    expect(page(html)).toBe("B");
    expect(html).not.toContain("Other");
  });

  test("an item shown inside a folder ends the trail, so the folder links too", () => {
    const html = renderToStaticMarkup(
      <FolderBreadcrumb folders={FOLDERS} folderId="f-b" current="Offer 2026" />
    );

    expect(links(html)).toEqual([
      ["title", "/documents"],
      ["A", "/documents?folder=f-a"],
      ["B", "/documents?folder=f-b"],
    ]);
    expect(page(html)).toBe("Offer 2026");
  });

  test("a folder the list does not hold leaves the root as a link back", () => {
    const html = renderToStaticMarkup(<FolderBreadcrumb folders={FOLDERS} folderId="f-gone" />);

    expect(links(html)).toEqual([["title", "/documents"]]);
    expect(page(html)).toBeNull();
    expect(html).not.toContain('data-slot="breadcrumb-separator"');
  });

  test("a folder name is rendered as text, never as markup", () => {
    const html = renderToStaticMarkup(
      <FolderBreadcrumb folders={[folder("f-x", "<b>x</b>", null)]} folderId="f-x" />
    );

    expect(html).toContain("&lt;b&gt;x&lt;/b&gt;");
    expect(html).not.toContain("<b>x</b>");
  });
});
