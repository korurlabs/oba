import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";
import type { ScopeContent } from "@/features/scope/hooks/use-scope-content";
import type { ScopeFile } from "@/features/scope/components/scope-files";

import type { PathMappingFilterParams } from "../hooks/use-path-mapping-filter-params";
import { PROVIDER_COMPARISON_ROWS, withCounts } from "../schemas/provider-comparison.fixture";
import { countedVersions, PathMappingBody, requestedVersionIds } from "./path-mapping-page";

const noop = () => undefined;

const messages = { ...sharedMessages, ...appMessages };

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

const NO_FILTERS: PathMappingFilterParams = {
  providers: [],
  kinds: [],
  delivery: [],
  diff: false,
  search: "",
};

function file(path: string, versionId: string): ScopeFile {
  return {
    path,
    mode: "FILE",
    sha256: null,
    size: null,
    target: null,
    alwaysOn: null,
    versionId,
    ownerId: "o-1",
  };
}

function body(props: Partial<Parameters<typeof PathMappingBody>[0]>): string {
  return markup(
    <PathMappingBody
      rows={PROVIDER_COMPARISON_ROWS}
      loading={false}
      error={null}
      onRetry={noop}
      scope={null}
      versionCount={0}
      filters={NO_FILTERS}
      onClearFilters={noop}
      {...props}
    />
  );
}

describe("PathMappingBody", () => {
  test("a failed load shows the error with a retry", () => {
    const html = body({ rows: undefined, error: new Error("Network Error") });
    expect(html).toContain('role="alert"');
    expect(html).toContain("Could not load the path mapping");
    expect(html).toContain("Try again");
  });

  test("shows the loading outline while the rows load", () => {
    expect(body({ rows: undefined, loading: true })).toContain('aria-busy="true"');
  });

  test("with no scope the sources show and the page says how to get counts", () => {
    const html = body({});
    expect(html).toContain("Choose a repository or pack");
    expect(html).toContain("In .agents/ (source)");
    expect(html).toContain("Claude Code");
    expect(html).toContain("Codex");
    expect(html).not.toContain("Cursor");
    expect(html).not.toContain('role="tab"');
  });

  test("above 20 versions the page says why the counts are missing", () => {
    expect(body({ scope: "repository:r-1", versionCount: 21 })).toContain("more than 20 versions");
  });

  test("a count shows beside its source, a null count shows nothing", () => {
    const html = body({ rows: withCounts([1, 3]), scope: "pack:p-1", versionCount: 1 });
    expect(html).toContain("(3)");
    expect(html).toContain("3 files");
    expect(html).not.toContain("(0)");
  });

  test("a filter that keeps nothing offers to clear it", () => {
    const html = body({ filters: { ...NO_FILTERS, search: "no-such-source" } });
    expect(html).toContain("No source matches");
    expect(html).toContain("Clear filters");
  });
});

describe("countedVersions", () => {
  const ready: ScopeContent = {
    status: "ready",
    files: [
      file("AGENTS.md", "v-1"),
      file(".agents/rules/a.md", "v-1"),
      file(".claude/settings.json", "v-2"),
    ],
    owners: [],
    release: null,
    newestReleaseNumber: null,
    version: null,
  };

  test("counts every version the scope takes a file from, once", () => {
    expect(countedVersions(false, true, ready)).toEqual({
      status: "ready",
      versionIds: ["v-1", "v-2"],
    });
  });

  test("no scope and an empty scope count no version", () => {
    expect(countedVersions(false, false, { status: "loading" })).toEqual({
      status: "ready",
      versionIds: [],
    });
    expect(countedVersions(false, true, { status: "empty", reason: "no-release" })).toEqual({
      status: "ready",
      versionIds: [],
    });
  });

  test("waits while the scope or its files load, and passes a failed read on", () => {
    expect(countedVersions(true, false, ready).status).toBe("loading");
    expect(countedVersions(false, true, { status: "loading" }).status).toBe("loading");
    const failed = countedVersions(false, true, {
      status: "error",
      error: new Error("x"),
      retry: noop,
    });
    expect(failed.status).toBe("error");
  });
});

describe("requestedVersionIds", () => {
  test("sends no id above the server's limit", () => {
    const many = Array.from({ length: 21 }, (_, index: number) => `v-${index}`);
    expect(requestedVersionIds(many)).toEqual([]);
    expect(requestedVersionIds(many.slice(0, 20))).toHaveLength(20);
  });
});
