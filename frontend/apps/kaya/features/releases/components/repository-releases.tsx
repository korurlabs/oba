"use client";

import type { ReactNode } from "react";
import Link from "next/link";
import { useTranslations } from "next-intl";
import { parseAsInteger, parseAsString, useQueryStates } from "nuqs";

import { FilterPopover, type FilterCategory } from "@oba/ui/sky/filter-popover";
import { ListToolbar } from "@oba/ui/sky/list-toolbar";
import { EmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { PackLink, RelativeTime, RepositoryLink, UserLink } from "@/components/common";
import { filterLabels, ListPagination } from "@/components/common/list-parts";
import { useRepositories } from "@/features/sessions/hooks/use-sessions";
import { describeError } from "@/lib/api/error-text";
import { useNow } from "@/lib/use-now";

import { useReleases } from "../hooks/use-releases";
import type { ReleaseResponse } from "../schemas";
import {
  releaseHref,
  scopeOptions,
  type ScopeOption,
} from "@/features/scope/components/scope-data";

export const RELEASES_PAGE_SIZE = 25;

/** The repository and page of the Releases tab, kept in the URL. */
const releaseParams = {
  repository: parseAsString,
  releasePage: parseAsInteger.withDefault(1),
};

/**
 * The change behind a release, as "backend version 7, proposed by Ada", with
 * the pack, the version and the person linked. For a change to the
 * repository's packs the version is the one the release was built on, not a
 * cause, which the version link's hover title says; the person is who
 * proposed that version, never who made the release. A release that came
 * without its cause version's details links the change only. The answer does
 * not say whether the proposer is an agent, so the link opens their sessions.
 */
function ReleaseCause({ release }: { release: ReleaseResponse }) {
  const t = useTranslations("releases");
  const versionLink = (chunks: ReactNode) => (
    <Link
      href={`/changes/${encodeURIComponent(release.causeVersionId)}`}
      title={t("causeHint")}
      className="hover:underline"
    >
      {chunks}
    </Link>
  );
  if (release.causeVersionNumber == null) return versionLink(t("cause"));
  return (
    <>
      {t.rich("causeOf", {
        number: release.causeVersionNumber,
        pack: () => <PackLink packId={release.causePackId} name={release.causePackName} />,
        version: versionLink,
        proposer: () => (
          <UserLink
            userId={release.causeVersionProposedBy}
            name={release.causeVersionProposedByName}
          />
        ),
      })}
    </>
  );
}

export function ReleaseRows({
  repositoryId,
  releases,
}: {
  repositoryId: string;
  releases: readonly ReleaseResponse[];
}) {
  const t = useTranslations("releases");
  const now = useNow(60_000);
  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>{t("columnRelease")}</TableHead>
          <TableHead>{t("columnCreated")}</TableHead>
          <TableHead>{t("columnCause")}</TableHead>
          <TableHead>{t("columnPaths")}</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {releases.map((release: ReleaseResponse) => (
          <TableRow key={release.id}>
            <TableCell className="font-medium">
              <Link href={releaseHref(repositoryId, release.number)} className="hover:underline">
                {t("releaseNumber", { number: release.number })}
              </Link>
            </TableCell>
            <TableCell className="whitespace-nowrap">
              <RelativeTime value={release.createdAt} now={now} />
            </TableCell>
            <TableCell>
              <ReleaseCause release={release} />
            </TableCell>
            <TableCell>{release.fileCount}</TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}

/**
 * The signed releases of one repository, newest first, each linking to the
 * files it delivered and to the version whose approval or pack change made it.
 * The list always shows one repository, the first until another is chosen,
 * so the repository is a filter with that default.
 */
export function RepositoryReleases({ tabs }: { tabs?: ReactNode }) {
  const t = useTranslations("releases");
  const tList = useTranslations("listParts");
  const tApi = useTranslations("apiErrors");
  const [{ repository, releasePage }, setParams] = useQueryStates(releaseParams);
  const repositories = useRepositories();
  const options = scopeOptions(repositories.data?.data ?? [], []).repositories;
  const chosen =
    options.find(
      (option: ScopeOption) =>
        option.scope.kind === "REPOSITORY" && option.scope.repositoryId === repository
    ) ?? options[0];
  const repositoryId = chosen?.scope.kind === "REPOSITORY" ? chosen.scope.repositoryId : "";
  const page = Math.max(1, releasePage);
  const releases = useReleases(repositoryId, page, RELEASES_PAGE_SIZE);
  const rows = releases.data?.data ?? [];
  const pagination = releases.data?.pagination ?? null;
  const defaultRepositoryId =
    options[0]?.scope.kind === "REPOSITORY" ? options[0].scope.repositoryId : undefined;
  const repositoryCategory: FilterCategory = {
    key: "repository",
    label: t("repositoryFilter"),
    mode: "single",
    searchable: true,
    options: options.map((option: ScopeOption) => ({
      value: option.scope.kind === "REPOSITORY" ? option.scope.repositoryId : "",
      label: option.label,
    })),
    value: repositoryId === "" ? null : repositoryId,
    defaultValue: defaultRepositoryId,
    // The first repository is the default, so choosing it keeps the URL short.
    onChange: (value: string | null) =>
      void setParams({
        repository: value === null || value === defaultRepositoryId ? null : value,
        releasePage: 1,
      }),
  };
  const toolbar = (
    <ListToolbar
      tabs={tabs}
      filters={
        chosen && (
          <FilterPopover
            categories={[repositoryCategory]}
            onClear={() => void setParams({ repository: null, releasePage: 1 })}
            labels={filterLabels(tList)}
          />
        )
      }
    />
  );
  if (repositories.error !== null && repositories.data === undefined) {
    return (
      <div className="flex flex-col gap-6">
        {toolbar}
        <LoadError
          title={t("repositoriesLoadError")}
          message={describeError(tApi, repositories.error)}
          onRetry={() => void repositories.refetch()}
        />
      </div>
    );
  }
  if (repositories.data === undefined) {
    return (
      <div className="flex flex-col gap-6">
        {toolbar}
        <TableLoading label={t("repositoriesLoading")} />
      </div>
    );
  }
  if (!chosen) {
    return (
      <div className="flex flex-col gap-6">
        {toolbar}
        <EmptyState title={t("noRepositoryTitle")} description={t("noRepositoryDescription")} />
      </div>
    );
  }
  return (
    <div className="flex flex-col gap-6">
      {toolbar}
      <h2>
        {t.rich("releasesOf", {
          repository: () => <RepositoryLink repositoryId={repositoryId} name={chosen.label} />,
        })}
      </h2>
      {releases.error !== null && releases.data === undefined ? (
        <LoadError
          title={t("loadError")}
          message={describeError(tApi, releases.error)}
          onRetry={() => void releases.refetch()}
        />
      ) : releases.data === undefined ? (
        <TableLoading label={t("loading")} />
      ) : rows.length === 0 ? (
        <EmptyState title={t("emptyTitle")} description={t("emptyDescription")} />
      ) : (
        <ReleaseRows repositoryId={repositoryId} releases={rows} />
      )}
      <ListPagination
        pagination={pagination}
        noun={t("paginationNoun")}
        onPageChange={(page: number) => void setParams({ releasePage: page })}
      />
    </div>
  );
}
