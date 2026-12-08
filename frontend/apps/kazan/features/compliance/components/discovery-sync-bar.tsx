"use client";

import { useTranslations } from "next-intl";
import { AlertCircle, RefreshCw } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import { useDiscoverySources, useSyncDiscovery } from "../hooks/use-discovery";
import type { DiscoverySourceResponse } from "../schemas";

interface DiscoverySyncBarProps {
  /** Organization admins may sync; members only read the state. */
  canManage: boolean;
}

/** One source: when it last ran, whether it runs or failed, and what waits for review. */
function SourceState({ source }: { source: DiscoverySourceResponse }) {
  const t = useTranslations("compliance.assets");
  const { formatDateTime } = useDateFormat();
  return (
    <li className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm">
      <span className="text-foreground font-medium">{t(`sources.${source.source}`)}</span>
      <span className="text-muted-foreground">
        {source.lastRunAt
          ? t("discovery.lastRun", { date: formatDateTime(source.lastRunAt) })
          : t("discovery.neverRun")}
      </span>
      {source.running && <span className="kazan-grid-chip">{t("discovery.running")}</span>}
      {source.lastError && (
        <span
          className="kazan-grid-chip text-destructive border-destructive/40"
          title={t("discovery.lastErrorHint")}
        >
          {t("discovery.lastError", { code: source.lastError })}
        </span>
      )}
      <span className={cn("kazan-grid-chip", source.newCount === 0 && "text-muted-foreground")}>
        {t("discovery.newCount", { count: source.newCount })}
      </span>
      {source.missingCount > 0 && (
        <span className="kazan-grid-chip border-dashed">
          {t("discovery.missingCount", { count: source.missingCount })}
        </span>
      )}
    </li>
  );
}

/**
 * A failed read of the sync state, with a retry. The sync bar and the
 * warnings on the inventory both depend on it.
 */
export function DiscoverySourcesLoadError() {
  const t = useTranslations("compliance.assets.discovery");
  const query = useDiscoverySources();
  return (
    <p role="alert" className="text-destructive flex items-center gap-2 text-sm">
      <AlertCircle aria-hidden className="size-4 shrink-0" />
      <span>{t("loadError")}</span>
      <Button
        type="button"
        variant="link"
        size="sm"
        className="h-auto p-0"
        disabled={query.isFetching}
        onClick={() => void query.refetch()}
      >
        {t("retry")}
      </Button>
    </p>
  );
}

/**
 * The sync state of the Azure and GitHub discovery sources, with "Sync now"
 * for admins. Hidden while no source is set up, since there is nothing to
 * sync then. The daily run keeps the finds current; a manual sync is for a
 * change the admin wants to see at once.
 */
export function DiscoverySyncBar({ canManage }: DiscoverySyncBarProps) {
  const t = useTranslations("compliance.assets.discovery");
  const query = useDiscoverySources();
  const sync = useSyncDiscovery();
  const sources = query.data?.data ?? [];

  if (query.isError) return <DiscoverySourcesLoadError />;
  if (query.isPending || sources.length === 0) return null;

  const allRunning = sources.every((source) => source.running);

  return (
    <section
      aria-label={t("title")}
      className="bg-card flex flex-col gap-3 border p-3 sm:flex-row sm:items-start sm:justify-between"
    >
      <ul className="flex flex-col gap-1.5">
        {sources.map((source) => (
          <SourceState key={source.source} source={source} />
        ))}
      </ul>
      {canManage && (
        <Button
          size="sm"
          variant="outline"
          className="shrink-0 gap-1.5 self-start"
          disabled={sync.isPending || allRunning}
          onClick={() => sync.mutate()}
        >
          <RefreshCw className={cn("size-4", sync.isPending && "animate-spin")} aria-hidden />
          {sync.isPending ? t("syncing") : t("syncNow")}
        </Button>
      )}
    </section>
  );
}
