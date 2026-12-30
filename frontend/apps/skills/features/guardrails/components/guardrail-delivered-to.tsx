"use client";

import { useTranslations } from "next-intl";

import { InfoTip } from "@oba/ui/sky/info-tip";
import { LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { PackLink, RepositoryLink } from "@/components/common";
import { useAllRepositories } from "@/features/repositories/hooks/use-repositories";
import type { ReadyScope } from "@/features/scope/components";
import { ownerById, reachedRepositoryIds } from "@/features/scope/components/owners";
import { isFileInForce, type ScopeFile } from "@/features/scope/components/scope-files";
import type { RepositoryListResponse as RepositoryResponse } from "@/features/repositories/schemas";
import { describeError } from "@/lib/api/error-text";

/**
 * The repositories a guardrail reaches, each linked to its page. A guardrail
 * is locked for child packs, so every repository that receives its pack, or a
 * child pack of it, gets it unchanged. A guardrail that only an open change
 * holds reaches nobody yet, so it lists no repositories.
 */
export function GuardrailDeliveredTo({ file, ready }: { file: ScopeFile; ready: ReadyScope }) {
  const t = useTranslations("guardrails.deliveredTo");
  if (isFileInForce(file, ready)) {
    return <DeliveredRepositories ownerId={file.ownerId} ready={ready} />;
  }
  return (
    <section className="flex flex-col gap-2">
      <h3 className="text-base font-semibold">{t("title")}</h3>
      <p className="text-muted-foreground text-sm">{t("notInForce")}</p>
    </section>
  );
}

function DeliveredRepositories({ ownerId, ready }: { ownerId: string; ready: ReadyScope }) {
  const t = useTranslations("guardrails.deliveredTo");
  const tApi = useTranslations("apiErrors");
  const query = useAllRepositories();
  const owner = ownerById(ready.owners, ownerId);
  const pack = <PackLink packId={ownerId} name={owner?.name} className="text-foreground" />;

  let body;
  if (query.error !== null && query.data === undefined) {
    body = (
      <LoadError
        title={t("loadError")}
        message={describeError(tApi, query.error)}
        onRetry={() => void query.refetch()}
      />
    );
  } else if (query.data === undefined) {
    body = <TableLoading label={t("loading")} />;
  } else {
    const repositories: RepositoryResponse[] = query.data.data ?? [];
    const ids = reachedRepositoryIds(ready.owners, ownerId, repositories);
    const reached = repositories.filter((repository: RepositoryResponse) =>
      ids.includes(repository.id)
    );
    body =
      reached.length === 0 ? (
        <p className="text-muted-foreground text-sm">{t.rich("none", { pack: () => pack })}</p>
      ) : (
        <ul className="flex flex-wrap gap-x-4 gap-y-1 text-sm" aria-label={t("title")}>
          {reached.map((repository: RepositoryResponse) => (
            <li key={repository.id}>
              <RepositoryLink repositoryId={repository.id} name={repository.name} />
            </li>
          ))}
        </ul>
      );
  }

  return (
    <section className="flex flex-col gap-2">
      <div className="flex items-center gap-1.5">
        <h3 className="text-base font-semibold">{t("title")}</h3>
        <InfoTip label={t("helpLabel")}>{t("help")}</InfoTip>
      </div>
      <p className="text-muted-foreground text-xs">{t.rich("source", { pack: () => pack })}</p>
      {body}
    </section>
  );
}
