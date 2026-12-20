"use client";

import { useTranslations } from "next-intl";
import { parseAsStringEnum, useQueryState } from "nuqs";
import { useState } from "react";

import { describeError } from "@/lib/api/error-text";
import { FilterPopover, type FilterCategory } from "@oba/ui/sky/filter-popover";
import { ListToolbar } from "@oba/ui/sky/list-toolbar";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { filterLabels } from "@/components/common/list-parts";
import { useNow } from "@/lib/use-now";

import { useAgents, useMachines } from "../hooks/use-machines";
import { MachineStatusSchema, type MachineQueryRequest, type MachineStatus } from "../schemas";
import { healthCounts, TOKEN_EXPIRY_WARNING_DAYS } from "./machine-health";
import { agentsByUserId, needsAgentList } from "./machine-text";
import { MachinesTable } from "./machines-table";
import { NewCloudKeyDialog } from "./new-cloud-key-dialog";
import { NewMachineDialog } from "./new-machine-dialog";
import { TokenReveal, type IssuedToken } from "./token-reveal";
import { USAGE_TICK_MS } from "./usage-data";

/** The status the list shows when nothing narrows it. */
const DEFAULT_STATUS: MachineStatus = "ACTIVE";

/** Both ways to register: a person's machine, and for an admin an agent's cloud key. */
function CreateButtons({ onCreated }: { onCreated: (issued: IssuedToken) => void }) {
  return (
    <div className="flex flex-wrap gap-2">
      <NewCloudKeyDialog onCreated={onCreated} />
      <NewMachineDialog onCreated={onCreated} />
    </div>
  );
}

/**
 * Every machine of the organization with its health and Claude usage,
 * reloaded every minute, with each agent's machine shown as that agent's
 * cloud key. Above the list it says how many machines record nothing or
 * stop recording soon, the first thing an admin comes here to learn.
 */
export function MachinesPage() {
  const t = useTranslations("machines");
  const tList = useTranslations("listParts");
  const tApi = useTranslations("apiErrors");
  const [status, setStatus] = useQueryState(
    "status",
    parseAsStringEnum(MachineStatusSchema.options).withDefault(DEFAULT_STATUS)
  );
  const params: MachineQueryRequest = { status };
  const machines = useMachines(params);
  const rows = machines.data?.data ?? [];
  const fallback = needsAgentList(rows);
  const agents = useAgents({ enabled: fallback });
  const now = useNow(USAGE_TICK_MS);
  const agentsById = agentsByUserId(agents.data?.data ?? []);
  const counts = healthCounts(rows, now);
  // The page shows a new token, not the dialog that registered it. Registering
  // from the empty state reloads the list, which swaps the empty state and the
  // dialog in it for the table, and would take the only copy of the token along.
  const [issued, setIssued] = useState<IssuedToken | null>(null);

  const statusCategory: FilterCategory = {
    key: "status",
    label: t("page.status"),
    mode: "single",
    options: [
      { value: "ACTIVE", label: t("active") },
      { value: "RETIRED", label: t("retired") },
    ],
    value: status,
    defaultValue: DEFAULT_STATUS,
    // Null drops the param, which the URL reads back as the default.
    onChange: (value: string | null) =>
      void setStatus(
        value === null || value === DEFAULT_STATUS ? null : MachineStatusSchema.parse(value)
      ),
  };

  return (
    <div className="flex flex-col gap-6">
      <PageHeading title={t("page.title")} description={t("page.description")} />
      <ListToolbar
        filters={
          <FilterPopover
            categories={[statusCategory]}
            onClear={() => void setStatus(null)}
            labels={filterLabels(tList)}
          />
        }
        create={<CreateButtons onCreated={setIssued} />}
      />
      {fallback && agents.error !== null && (
        <p className="text-warning-text text-sm" role="status">
          {t("page.agentsFailed", { reason: describeError(tApi, agents.error) })}
        </p>
      )}
      {machines.error !== null && machines.data === undefined ? (
        <LoadError
          title={t("page.loadFailed")}
          message={describeError(tApi, machines.error)}
          onRetry={() => void machines.refetch()}
        />
      ) : machines.data === undefined ? (
        <TableLoading label={t("page.loading")} />
      ) : rows.length === 0 ? (
        <ListEmptyState
          filtered={status !== DEFAULT_STATUS}
          onClearFilters={() => void setStatus(null)}
          create={<CreateButtons onCreated={setIssued} />}
          labels={{
            emptyTitle: t("page.emptyTitle"),
            emptyDescription: t("page.emptyDescription"),
            filteredTitle: t("page.filteredTitle"),
            filteredDescription: t("page.filteredDescription"),
            clearFilters: tList("clearFilters"),
          }}
        />
      ) : (
        <>
          {machines.error !== null && (
            <p className="text-warning-text text-sm" role="status">
              {t("page.reloadFailed", { reason: describeError(tApi, machines.error) })}
            </p>
          )}
          {counts.broken > 0 && (
            <p className="text-error text-sm" role="status">
              {t("page.broken", { count: counts.broken })}
            </p>
          )}
          {counts.expiring > 0 && (
            <p className="text-warning-text text-sm" role="status">
              {t("page.expiringSoon", { count: counts.expiring, days: TOKEN_EXPIRY_WARNING_DAYS })}
            </p>
          )}
          <MachinesTable machines={rows} now={now} agents={agentsById} />
        </>
      )}
      <TokenReveal
        token={issued?.token ?? null}
        machineName={issued?.machineName ?? ""}
        agentName={issued?.agentName ?? null}
        onClose={() => setIssued(null)}
      />
    </div>
  );
}
