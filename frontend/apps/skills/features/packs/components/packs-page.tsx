"use client";

import type { ReactNode } from "react";
import { useTranslations } from "next-intl";
import { parseAsString, useQueryState } from "nuqs";

import { InfoTip } from "@oba/ui/sky/info-tip";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { EmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { ListToolbar, NewButton } from "@/features/scope/components/list-toolbar";
import { NewPackDialog } from "@/features/scope/components/new-pack-dialog";
import { ownerById } from "@/features/scope/components/owners";
import { PackTree } from "@/features/scope/components/pack-tree";
import type { Scope } from "@/features/scope/components/scope-data";
import { useOwners } from "@/features/scope/hooks/use-owners";
import type { ScopeState } from "@/features/scope/hooks/use-scope";
import type { Owner } from "@/features/scope/schemas";
import type { RepositoryResponse } from "@/features/sessions/schemas";
import { describeError } from "@/lib/api/error-text";
import { SkillsApiError } from "@/lib/api/errors";
import { useIdentity } from "@/lib/identity/identity-context";

import { usePackDetail } from "../hooks/use-packs";
import { shownPackId } from "./pack-data";
import { PackInForce } from "./pack-in-force";
import { PackName } from "./pack-name";
import { PackRepositories } from "./pack-repositories";
import { PackVersions } from "./pack-versions";

function PackDetail({
  packId,
  owners,
  repositories,
  onSelect,
}: {
  packId: string;
  owners: readonly Owner[];
  repositories: readonly RepositoryResponse[];
  onSelect: (packId: string) => void;
}) {
  const t = useTranslations("packs.detail");
  const tApi = useTranslations("apiErrors");
  const detail = usePackDetail(packId);
  const pack = detail.data?.data ?? undefined;

  if (detail.error !== null && detail.data === undefined) {
    if (detail.error instanceof SkillsApiError && detail.error.status === 404) {
      return <EmptyState title={t("notFoundTitle")} description={t("notFoundDescription")} />;
    }
    return (
      <LoadError
        title={t("loadError")}
        message={describeError(tApi, detail.error)}
        onRetry={() => void detail.refetch()}
      />
    );
  }
  if (pack === undefined) return <TableLoading label={t("loading")} />;

  const parentId = pack.parentPackId ?? null;
  const parent = parentId ? ownerById(owners, parentId) : undefined;
  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-col gap-2">
        <PackName key={`${pack.id}-${pack.name}`} pack={pack} />
        <div className="flex items-center gap-1.5 text-sm">
          <span className="text-muted-foreground">{t("parent")}</span>
          {parentId === null ? (
            <span>{t("noParent")}</span>
          ) : parent ? (
            <button
              type="button"
              className="font-mono underline-offset-2 hover:underline"
              onClick={() => onSelect(parent.id)}
            >
              {parent.name}
            </button>
          ) : (
            <span className="text-muted-foreground">{t("unknownParent")}</span>
          )}
          <InfoTip label={t("parentHelpLabel")}>{t("parentHelp")}</InfoTip>
        </div>
        <PackInForce
          currentVersionId={pack.currentVersionId ?? null}
          listed={ownerById(owners, pack.id)}
        />
      </div>
      <PackRepositories pack={pack} repositories={repositories} />
      <PackVersions key={pack.id} packId={pack.id} />
    </div>
  );
}

/**
 * The organization's packs: the pack tree on the left, and for the pack in
 * the URL (`pack`) its name, parent, the repositories that compose it and
 * its versions. An owner adds a pack from the toolbar, by default as a child
 * of the selected pack.
 */
export function PacksPage() {
  const t = useTranslations("packs");
  const tApi = useTranslations("apiErrors");
  const { can } = useIdentity();
  const [requested, setRequested] = useQueryState("pack", parseAsString);
  const { owners, repositories, error, retry } = useOwners();
  const loading = owners === undefined && error === null;
  const packId = owners ? shownPackId(requested, owners) : null;

  const select = (next: string) => void setRequested(next);
  const treeState: ScopeState = {
    scope: packId === null ? null : { kind: "PACK", packId },
    options: { repositories: [], packs: [] },
    owners: owners ?? [],
    release: null,
    setScope: (next: Scope) => {
      if (next.kind === "PACK") select(next.packId);
    },
    loading,
    error,
    retry,
  };

  const newPack = (trigger: ReactNode) =>
    owners !== undefined && (
      <NewPackDialog
        owners={owners}
        defaultParentId={packId}
        onCreated={(next: Scope) => {
          if (next.kind === "PACK") select(next.packId);
        }}
        trigger={trigger}
      />
    );

  let body;
  if (error !== null) {
    body = (
      <LoadError title={t("loadError")} message={describeError(tApi, error)} onRetry={retry} />
    );
  } else if (owners === undefined) {
    body = <TableLoading label={t("loading")} />;
  } else if (packId === null) {
    body = (
      <EmptyState
        title={t("emptyTitle")}
        description={can("OWNER") ? t("emptyOwner") : t("emptyMember")}
        action={can("OWNER") ? newPack(<NewButton label={t("newPack")} />) : undefined}
      />
    );
  } else {
    body = (
      <PackDetail
        key={packId}
        packId={packId}
        owners={owners}
        repositories={repositories ?? []}
        onSelect={select}
      />
    );
  }

  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={t("title")}
        description={
          <div className="text-muted-foreground flex items-center gap-2">
            <p>{t("description")}</p>
            <InfoTip label={t("helpLabel")}>{t("help")}</InfoTip>
          </div>
        }
      />
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-[16rem_minmax(0,1fr)]">
        <aside className="lg:border-r lg:pr-4">
          {owners !== undefined && error === null && <PackTree state={treeState} />}
        </aside>
        <div className="flex min-w-0 flex-col gap-6">
          {owners !== undefined && error === null && can("OWNER") && (
            <ListToolbar create={newPack(<NewButton label={t("newPack")} />)} />
          )}
          {body}
        </div>
      </div>
    </div>
  );
}
