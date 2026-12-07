import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import type { FrameworkListResponse } from "../schemas";

// The framework read is a stand-in; the tile and the messages are real.
let frameworks: FrameworkListResponse[];
let state: { isPending: boolean; isError: boolean };

const actualSoa = { ...(await import("../hooks/use-statement-of-applicability")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

mock.module("../hooks/use-statement-of-applicability", () => ({
  ...actualSoa,
  useFramework: () => ({
    data: state.isPending || state.isError ? undefined : { data: frameworks },
    ...state,
    isFetching: false,
    refetch: () => Promise.resolve(),
  }),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ children, href }: { children: ReactNode; href: string }) => (
    <a href={href}>{children}</a>
  ),
}));

afterAll(() => {
  mock.module("../hooks/use-statement-of-applicability", () => actualSoa);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { IsoReadinessTile } = await import("./iso-readiness-tile");

function framework(
  readiness: Partial<FrameworkListResponse["readiness"]> = {}
): FrameworkListResponse {
  return {
    id: "f-1",
    key: "ISO27001:2022",
    name: "ISO/IEC 27001",
    version: "2022",
    publisher: "ISO/IEC",
    description: null,
    readiness: {
      requirementCount: 93,
      applicableCount: 90,
      notApplicableCount: 3,
      implementedCount: 40,
      partiallyImplementedCount: 10,
      notImplementedCount: 40,
      readinessPercentage: 50,
      ...readiness,
    },
  };
}

function markup(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <IsoReadinessTile />
    </NextIntlClientProvider>
  );
}

const tile = en.compliance.isoTile;

beforeEach(() => {
  frameworks = [framework()];
  state = { isPending: false, isError: false };
});

describe("IsoReadinessTile", () => {
  test("shows readiness and the not implemented count, and opens Requirements", () => {
    const html = markup();
    expect(html).toContain('href="/compliance/requirements"');
    expect(html).toContain(tile.title);
    expect(html).toContain(">50%<");
    expect(html).toContain("40 not implemented");
    expect(html).toContain(tile.open);
  });

  test("shows a dash when nothing is applicable", () => {
    frameworks = [
      framework({ applicableCount: 0, readinessPercentage: 0, notImplementedCount: 0 }),
    ];
    const html = markup();
    expect(html).toContain(">–<");
    expect(html).not.toContain(">0%<");
  });

  test("loading shows a busy tile, a failure an error with retry", () => {
    state = { isPending: true, isError: false };
    expect(markup()).toContain('aria-busy="true"');
    state = { isPending: false, isError: true };
    const html = markup();
    expect(html).toContain(tile.loadError);
    expect(html).toContain(en.errors.tryAgain);
  });

  test("says so, without a link, while the framework is not set up", () => {
    frameworks = [];
    const html = markup();
    expect(html).toContain(tile.missing);
    expect(html).not.toContain("href=");
  });
});
