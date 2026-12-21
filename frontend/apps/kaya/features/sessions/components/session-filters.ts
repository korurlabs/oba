import type { FilterCategory } from "@oba/ui/sky/filter-popover";

import { withChosen } from "@/components/common/list-parts";
import type { AccountListResponse } from "@/features/accounts/schemas";
import type { ClaudePlanTranslator } from "@/lib/claude-plan";

import type { SessionFilterParams } from "../hooks/use-session-filter-params";
import type {
  RepositoryResponse,
  SessionFilterMachine,
  SessionFilterSubscription,
  SessionFilterUser,
  SessionFiltersResponse,
} from "../schemas";
import { subscriptionOptionLabel, type SessionsTranslator } from "./wall-data";

/** Every filter of the wall cleared, the search included. */
export const NO_SESSION_FILTERS: Partial<SessionFilterParams> = {
  search: null,
  repositoryId: null,
  userId: null,
  machineId: null,
  model: null,
  accountOrganizationUuid: null,
  accountId: null,
  ended: null,
};

/** Whether the search or a filter narrows the wall. */
export function sessionsFiltered(filters: SessionFilterParams): boolean {
  for (const key of Object.keys(NO_SESSION_FILTERS) as (keyof SessionFilterParams)[]) {
    if (filters[key] !== null) return true;
  }
  return false;
}

/**
 * The wall's filter categories, one per value the API offers. Each lists only
 * what the sessions the viewer may read hold, except the Claude accounts,
 * which are every account of the organization, and choosing a user narrows the
 * machines to that user's own. A viewer who reads only their own sessions and
 * those of their agents gets no user choice while those sessions name a single
 * user, since it would offer only themselves; a user already chosen in the URL
 * keeps its category so it stays visible and can be cleared.
 */
export function sessionFilterCategories(
  t: SessionsTranslator,
  tPlan: ClaudePlanTranslator,
  filters: SessionFilterParams,
  onChange: (change: Partial<SessionFilterParams>) => void,
  options: SessionFiltersResponse | undefined,
  repositories: readonly RepositoryResponse[] | undefined,
  readsEverySession: boolean,
  accounts?: readonly AccountListResponse[]
): FilterCategory[] {
  const machines = (options?.machines ?? []).filter(
    (machine: SessionFilterMachine) => filters.userId === null || machine.userId === filters.userId
  );
  const users = options?.users ?? [];
  const offersUsers = readsEverySession || users.length >= 2 || filters.userId !== null;
  const categories: FilterCategory[] = [
    {
      key: "repositoryId",
      label: t("filters.repository"),
      mode: "single",
      searchable: true,
      options: withChosen(
        (repositories ?? []).map((repository: RepositoryResponse) => ({
          value: repository.id,
          label: repository.name,
        })),
        filters.repositoryId
      ),
      value: filters.repositoryId,
      onChange: (repositoryId: string | null) => onChange({ repositoryId }),
    },
    {
      key: "userId",
      label: t("filters.user"),
      mode: "single",
      searchable: true,
      options: withChosen(
        users.map((user: SessionFilterUser) => ({
          value: user.id,
          label: user.displayName,
        })),
        filters.userId
      ),
      value: filters.userId,
      onChange: (userId: string | null) => onChange({ userId, machineId: null }),
    },
    {
      key: "machineId",
      label: t("filters.machine"),
      mode: "single",
      searchable: true,
      options: withChosen(
        machines.map((machine: SessionFilterMachine) => ({
          value: machine.id,
          label: machine.machineName,
        })),
        filters.machineId
      ),
      value: filters.machineId,
      onChange: (machineId: string | null) => onChange({ machineId }),
    },
    {
      key: "model",
      label: t("filters.model"),
      mode: "single",
      options: withChosen(
        (options?.models ?? []).map((model: string) => ({ value: model, label: model })),
        filters.model
      ),
      value: filters.model,
      onChange: (model: string | null) => onChange({ model }),
    },
    {
      key: "accountOrganizationUuid",
      label: t("filters.subscription"),
      mode: "single",
      options: withChosen(
        (options?.subscriptions ?? []).map((subscription: SessionFilterSubscription) => ({
          value: subscription.uuid,
          label: subscriptionOptionLabel(t, tPlan, subscription),
        })),
        filters.accountOrganizationUuid
      ),
      value: filters.accountOrganizationUuid,
      onChange: (accountOrganizationUuid: string | null) => onChange({ accountOrganizationUuid }),
    },
    {
      key: "accountId",
      label: t("filters.account"),
      mode: "single",
      searchable: true,
      options: withChosen(
        (accounts ?? []).map((account: AccountListResponse) => ({
          value: account.id,
          label: account.accountEmail,
          hint: account.accountOrganizationName ?? undefined,
        })),
        filters.accountId
      ),
      value: filters.accountId,
      onChange: (accountId: string | null) => onChange({ accountId }),
    },
    {
      key: "ended",
      label: t("filters.status"),
      mode: "single",
      options: [
        { value: "false", label: t("filters.notEnded") },
        { value: "true", label: t("filters.ended") },
      ],
      value: filters.ended === null ? null : String(filters.ended),
      onChange: (value: string | null) =>
        onChange({ ended: value === null ? null : value === "true" }),
    },
  ];
  return offersUsers
    ? categories
    : categories.filter((category: FilterCategory) => category.key !== "userId");
}
