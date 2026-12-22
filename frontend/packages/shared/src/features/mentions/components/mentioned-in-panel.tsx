"use client";

import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/components/button";
import { Skeleton } from "@oba/ui/components/skeleton";

import { isApiError } from "../../../api/axios";
import { appPathUrl } from "../../inbox/lib/app-path-url";
import { useOrganizationId } from "../../organizations/hooks/use-organization-id";
import { useMentionedIn } from "../hooks/use-mentions";
import { MENTION_TYPE_ICONS, mentionTypeName } from "../lib/mention-type";
import type { MentionEntityType, MentionTarget } from "../schemas";

/** True when the server refused the member, who may then no longer read earlier rows. */
function isAccessRefused(error: unknown): boolean {
  return isApiError(error) && (error.status === 401 || error.status === 403);
}

function MentionSourceRow({ source }: { source: MentionTarget }) {
  const t = useTranslations("mentions");
  const typeName = mentionTypeName(source.type);
  const Icon = MENTION_TYPE_ICONS[typeName];
  const href = source.app === null ? null : appPathUrl(source.app, source.path);

  return (
    <li className="flex items-center gap-3 py-2">
      <Icon className="text-muted-foreground size-4 shrink-0" aria-hidden="true" />
      <span className="sr-only">{t(`types.${typeName}`)}</span>
      {href === null ? (
        <span className="text-foreground min-w-0 flex-1 truncate text-sm">{source.label}</span>
      ) : (
        // A plain link, because the item can live in another app than this one.
        <a
          href={href}
          className="text-primary min-w-0 flex-1 truncate text-sm underline-offset-2 hover:underline"
        >
          {source.label}
        </a>
      )}
    </li>
  );
}

/**
 * The items that mention one item, each linked to its page. Mentions are made
 * in the text of those items, so this section only shows them.
 *
 * It renders nothing for an item the member cannot read: a retry cannot help
 * there, and rows from an earlier answer are no longer theirs to see.
 */
export function MentionedInPanel({ type, id }: { type: MentionEntityType; id: string }) {
  const t = useTranslations("mentions");
  const organizationId = useOrganizationId() ?? "";
  const { data, error, isPending, isError, isFetching, refetch } = useMentionedIn(
    organizationId,
    type,
    id
  );

  if (isApiError(error, "MEN_NOT_001")) {
    return null;
  }

  const sources = data === undefined || isAccessRefused(error) ? [] : data;

  return (
    <section className="flex flex-col gap-2">
      <h3 className="text-sm font-semibold">{t("title")}</h3>
      {isPending && (
        <div className="flex flex-col gap-2" aria-busy="true">
          <Skeleton className="h-6 w-full" />
          <Skeleton className="h-6 w-2/3" />
        </div>
      )}
      {isError && (
        <div role="alert" className="flex flex-col items-start gap-2">
          <p className="text-destructive text-sm">{t("loadError")}</p>
          <Button
            type="button"
            variant="outline"
            size="sm"
            disabled={isFetching}
            onClick={() => void refetch()}
          >
            {t("retry")}
          </Button>
        </div>
      )}
      {!isPending && !isError && sources.length === 0 && (
        <p className="text-muted-foreground text-sm">{t("empty")}</p>
      )}
      {sources.length > 0 && (
        <ul className="divide-border flex flex-col divide-y">
          {sources.map(({ source }) => (
            <MentionSourceRow key={`${source.type}:${source.id}`} source={source} />
          ))}
        </ul>
      )}
    </section>
  );
}
