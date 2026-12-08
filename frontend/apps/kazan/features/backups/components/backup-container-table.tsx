"use client";

import { useTranslations } from "next-intl";
import { Card } from "@/components/ui/card";
import { cn } from "@/lib/utils";
import type { BackupSourceContainerSummaryResponse } from "../schemas";

/**
 * The containers of a storage account as Azure listed them at the last
 * check, each with whether the vault's daily copy includes it. A container
 * left out of the copy is lost with the account, so it reads No in red and
 * turns the source Needs attention.
 */
export function BackupContainerTable({
  containers,
}: {
  containers: BackupSourceContainerSummaryResponse[];
}) {
  const t = useTranslations("backupRuns");
  return (
    <Card className="flex flex-col gap-3 p-5">
      <h2 className="kazan-grid-label flex items-center gap-2">{t("containers.title")}</h2>
      {containers.length === 0 ? (
        <p className="text-muted-foreground text-sm">{t("containers.empty")}</p>
      ) : (
        <table className="w-full border-collapse text-sm">
          <thead>
            <tr className="border-border border-b">
              <th
                scope="col"
                className="text-muted-foreground py-2 pr-3 text-left text-xs font-semibold"
              >
                {t("containers.columns.name")}
              </th>
              <th
                scope="col"
                className="text-muted-foreground py-2 text-left text-xs font-semibold"
              >
                {t("containers.columns.inVaultCopy")}
              </th>
            </tr>
          </thead>
          <tbody>
            {containers.map((container) => (
              <tr key={container.id} className="border-border/60 border-b last:border-b-0">
                <td className="text-foreground py-2.5 pr-3 font-mono text-[13px] break-all">
                  {container.name}
                </td>
                <td
                  className={cn(
                    "py-2.5 font-semibold",
                    container.inVaultCopy
                      ? "text-green-700 dark:text-green-400"
                      : "text-red-700 dark:text-red-400"
                  )}
                >
                  {container.inVaultCopy ? t("yes") : t("no")}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      <p className="text-muted-foreground text-xs">{t("containers.note")}</p>
    </Card>
  );
}
