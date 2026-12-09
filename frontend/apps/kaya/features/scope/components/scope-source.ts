import type { useTranslations } from "next-intl";

import { STATUS_BADGES } from "@/features/changes/components/change-data";
import type { ReleaseDetailResponse } from "@/features/releases/schemas";
import type { VersionDetailResponse } from "@/features/versions/schemas";
import { dateTimeText, type TimeTranslator } from "@/lib/format-time";

import type { Scope } from "./scope-data";

/** The translator of the `scope` messages, for the source texts built outside a component. */
export type ScopeTranslator = ReturnType<typeof useTranslations<"scope">>;

/** What the scope source reads of a loaded scope. */
export type SourceScope = {
  scope: Scope;
  release: Pick<ReleaseDetailResponse, "number" | "createdAt" | "fileCount"> | null;
  newestReleaseNumber: number | null;
  version: Pick<VersionDetailResponse, "number" | "status" | "files"> | null;
};

/** Which release or version the page shows, in one sentence; `name` is the scope's label. */
export function scopeSourceText(
  t: ScopeTranslator,
  tTime: TimeTranslator,
  source: SourceScope,
  name: string
): string {
  if (source.release) {
    return t("source.release", {
      name,
      number: source.release.number,
      date: dateTimeText(tTime, source.release.createdAt),
      paths: source.release.fileCount,
    });
  }
  if (source.version) {
    return t("source.version", {
      name,
      number: source.version.number,
      status: STATUS_BADGES[source.version.status].label.toLowerCase(),
      files: source.version.files.length,
    });
  }
  return t("source.noVersion", { name });
}

/** The scope in a few words, "Pack village" or the repository's name, for the slim source line. */
export function scopeSourceLabel(
  t: ScopeTranslator,
  source: Pick<SourceScope, "scope">,
  name: string
): string {
  return source.scope.kind === "PACK" ? t("source.packLabel", { name }) : name;
}

/** The newest release number when the page shows an older release of a repository, else null. */
export function newerRelease(
  source: Pick<SourceScope, "release" | "newestReleaseNumber">
): number | null {
  const newest = source.newestReleaseNumber;
  return source.release !== null && newest !== null && source.release.number !== newest
    ? newest
    : null;
}

/** A pack's grey mark in the pack tree, `v<N>` of its current version; null without one. */
export function packVersionMark(
  t: ScopeTranslator,
  version: Pick<VersionDetailResponse, "number"> | null
): string | null {
  return version === null ? null : t("tree.versionMark", { number: version.number });
}

/** A repository's grey mark in the pack tree, `r<N>` of its newest release; null without one. */
export function releaseMark(
  t: ScopeTranslator,
  release: Pick<ReleaseDetailResponse, "number"> | null
): string | null {
  return release === null ? null : t("tree.releaseMark", { number: release.number });
}

/** The tooltip of a pack's row in the tree: its current version, status and file count. */
export function packVersionTip(
  t: ScopeTranslator,
  version: Pick<VersionDetailResponse, "number" | "status" | "files"> | null
): string {
  if (version === null) return t("tree.noVersion");
  return t("tree.versionTip", {
    number: version.number,
    status: STATUS_BADGES[version.status].label.toLowerCase(),
    files: version.files.length,
  });
}

/** The tooltip of a repository's row in the tree: its newest release, date and delivered paths. */
export function releaseTip(
  t: ScopeTranslator,
  tTime: TimeTranslator,
  release: Pick<ReleaseDetailResponse, "number" | "createdAt" | "fileCount"> | null
): string {
  if (release === null) return t("tree.noRelease");
  return t("tree.releaseTip", {
    number: release.number,
    date: dateTimeText(tTime, release.createdAt),
    paths: release.fileCount,
  });
}
