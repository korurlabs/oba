"use client";

import type { ReactNode } from "react";
import Link from "next/link";
import { useTranslations } from "next-intl";
import { parseAsStringEnum, useQueryState } from "nuqs";

import { Badge } from "@oba/ui/sky/badge";
import { FilterPopover, type FilterCategory } from "@oba/ui/sky/filter-popover";
import { ListToolbar } from "@oba/ui/sky/list-toolbar";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@oba/ui/sky/tabs";
import { RepositoryReleases } from "@/features/releases/components/repository-releases";
import { ownerLabel } from "@/features/scope/components/owner-labels";
import { useOwners } from "@/features/scope/hooks/use-owners";
import type { Owner } from "@/features/scope/schemas";
import { VersionStatusSchema, type VersionStatus } from "@/features/versions/schemas";
import { useMembers } from "@/features/members/hooks/use-members";
import { filterLabels, ListPagination, withChosen } from "@/components/common/list-parts";
import { describeError } from "@/lib/api/error-text";
import { ageText } from "@/lib/format-time";
import { memberName } from "@/lib/identity/member-name";
import { useNow } from "@/lib/use-now";

import { useChangeFilterParams } from "../hooks/use-change-filter-params";
import { useChanges } from "../hooks/use-changes";
import type { ChangeResponse } from "../schemas";
import {
  STATUS_VARIANTS,
  STATUS_FILTERS,
  approverText,
  toChangeQuery,
  versionOwnerLabel,
} from "./change-data";

export type ChangeRowsProps = {
  changes: readonly ChangeResponse[];
  /** Every pack, to name each change's pack; undefined while they load. */
  owners: readonly Owner[] | undefined;
  memberNames: ReadonlyMap<string, string>;
  now: number;
};

/** The changes as table rows: pack and number, status, source, proposer, reason, approver. */
export function ChangeRows({ changes, owners, memberNames, now }: ChangeRowsProps) {
  const t = useTranslations("changes");
  const tScope = useTranslations("scope");
  const tMember = useTranslations("memberName");
  const tTime = useTranslations("time");
  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>{t("list.columnChange")}</TableHead>
          <TableHead>{t("list.columnStatus")}</TableHead>
          <TableHead>{t("list.columnSource")}</TableHead>
          <TableHead>{t("list.columnProposedBy")}</TableHead>
          <TableHead>{t("list.columnReason")}</TableHead>
          <TableHead>{t("list.columnApproval")}</TableHead>
          <TableHead>{t("list.columnUpdated")}</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {changes.map((change: ChangeResponse) => {
          const { version } = change;
          return (
            <TableRow key={version.id} className="align-top">
              <TableCell className="font-medium">
                <Link
                  href={`/changes/${encodeURIComponent(version.id)}`}
                  className="hover:underline"
                >
                  {t("list.changeName", {
                    owner: versionOwnerLabel(t, tScope, version, owners),
                    number: version.number,
                  })}
                </Link>
              </TableCell>
              <TableCell>
                <Badge variant={STATUS_VARIANTS[version.status]}>
                  {t(`status.${version.status}`)}
                </Badge>
              </TableCell>
              <TableCell className="whitespace-nowrap">{t(`source.${version.source}`)}</TableCell>
              <TableCell className="whitespace-nowrap">
                {memberName(tMember, version.proposedBy, memberNames)}
              </TableCell>
              <TableCell className="max-w-sm break-words whitespace-normal">
                {version.reason ?? (
                  <span className="text-muted-foreground">{t("list.notSubmitted")}</span>
                )}
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <div>{approverText(t, change.requiredRole)}</div>
                <div className="text-muted-foreground text-xs">
                  {t("list.reviewCount", { count: change.reviews.length })}
                </div>
              </TableCell>
              <TableCell className="whitespace-nowrap">
                {ageText(tTime, version.updatedAt ?? version.createdAt, now)}
              </TableCell>
            </TableRow>
          );
        })}
      </TableBody>
    </Table>
  );
}

const VIEWS = ["changes", "releases"] as const;

/**
 * The organization's config changes, and the releases they produced per
 * repository. The two are different lists, so they are tabs of the toolbar,
 * kept in the URL as `view`; each list brings its own filters.
 */
export function ChangesPage() {
  const t = useTranslations("changes");
  const [view, setView] = useQueryState(
    "view",
    parseAsStringEnum([...VIEWS]).withDefault("changes")
  );
  const tabs = (
    <TabsList>
      <TabsTrigger value="changes">{t("page.proposalsTab")}</TabsTrigger>
      <TabsTrigger value="releases">{t("page.releasesTab")}</TabsTrigger>
    </TabsList>
  );
  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={t("page.title")}
        description={
          <p className="text-muted-foreground">
            {t.rich("page.description", { code: (chunks) => <code>{chunks}</code> })}
          </p>
        }
      />
      <Tabs
        value={view}
        onValueChange={(next: string) => {
          const found = VIEWS.find((entry) => entry === next);
          if (found) void setView(found);
        }}
      >
        <TabsContent value="changes">
          {view === "changes" && <ChangeList tabs={tabs} />}
        </TabsContent>
        <TabsContent value="releases">
          {view === "releases" && <RepositoryReleases tabs={tabs} />}
        </TabsContent>
      </Tabs>
    </div>
  );
}

/**
 * Every proposed config change of the organization, newest first: drafts,
 * changes in review and released versions, filtered by status and by pack.
 */
function ChangeList({ tabs }: { tabs: ReactNode }) {
  const t = useTranslations("changes");
  const tScope = useTranslations("scope");
  const tList = useTranslations("listParts");
  const tApi = useTranslations("apiErrors");
  const [filters, setFilters] = useChangeFilterParams();
  const changes = useChanges(toChangeQuery(filters));
  const { owners, error: ownersError } = useOwners();
  const members = useMembers();
  const now = useNow(60_000);
  const rows = changes.data?.data ?? [];
  const pagination = changes.data?.pagination ?? null;
  const memberNames = new Map(
    (members.data?.data ?? []).map((member) => [member.userId, member.displayName])
  );
  const lookupError = members.error ?? ownersError;
  const filtered = filters.status !== null || filters.packId !== null;
  const clear = () => void setFilters({ status: null, packId: null, page: 1 });
  const categories: FilterCategory[] = [
    {
      key: "status",
      label: t("list.statusFilter"),
      mode: "single",
      options: STATUS_FILTERS.map((status: VersionStatus) => ({
        value: status,
        label: t(`status.${status}`),
      })),
      value: filters.status,
      onChange: (value: string | null) =>
        void setFilters({
          status: value === null ? null : VersionStatusSchema.parse(value),
          page: 1,
        }),
    },
    {
      key: "packId",
      label: t("list.packFilter"),
      mode: "single",
      searchable: true,
      options: withChosen(
        (owners ?? []).map((owner: Owner) => ({
          value: owner.id,
          label: ownerLabel(tScope, owner),
        })),
        filters.packId
      ),
      value: filters.packId,
      onChange: (packId: string | null) => void setFilters({ packId, page: 1 }),
    },
  ];

  return (
    <div className="flex flex-col gap-6">
      <ListToolbar
        tabs={tabs}
        filters={
          <FilterPopover categories={categories} onClear={clear} labels={filterLabels(tList)} />
        }
      />
      {lookupError !== null && (
        <p className="text-warning-text text-sm" role="status">
          {t("list.lookupError", { reason: describeError(tApi, lookupError) })}
        </p>
      )}
      {changes.error !== null && changes.data === undefined ? (
        <LoadError
          title={t("list.loadError")}
          message={describeError(tApi, changes.error)}
          onRetry={() => void changes.refetch()}
        />
      ) : changes.data === undefined ? (
        <TableLoading label={t("list.loading")} />
      ) : rows.length === 0 ? (
        <ListEmptyState
          filtered={filtered || filters.page > 1}
          onClearFilters={clear}
          labels={{
            emptyTitle: t("list.emptyTitle"),
            emptyDescription: t("list.emptyDescription"),
            filteredTitle: t("list.filteredTitle"),
            filteredDescription: t("list.filteredDescription"),
            clearFilters: tList("clearFilters"),
          }}
        />
      ) : (
        <ChangeRows changes={rows} owners={owners} memberNames={memberNames} now={now} />
      )}
      <ListPagination
        pagination={pagination}
        noun={t("list.paginationNoun")}
        onPageChange={(page: number) => void setFilters({ page })}
      />
    </div>
  );
}
