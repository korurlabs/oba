"use client";

import { useState } from "react";
import { parseAsStringEnum, useQueryStates } from "nuqs";

import { ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { Tabs, TabsList, TabsTrigger } from "@oba/ui/sky/tabs";
import { CLEAR_FILTERS_LABEL } from "@/components/common/list-parts";
import { NewFileButton } from "@/features/rules/components/rules-page";
import { ScopePage, type ReadyScope } from "@/features/scope/components";
import { ListToolbar } from "@/features/scope/components/list-toolbar";
import { mountRefOf } from "@/features/scope/components/mount-paths";
import { editTarget } from "@/features/scope/components/scope-data";
import type { ScopeFile } from "@/features/scope/components/scope-files";
import { useCurrentQuery } from "@/features/rules/components/file-detail";
import { describeError } from "@/lib/api/error-text";

import { GUARDRAIL_VERSIONS_MAX, useGuardrails } from "../hooks/use-guardrails";
import { GuardrailCard } from "./guardrail-card";
import {
  GUARDRAIL_TYPE_FILTERS,
  TYPE_FILTER_LABELS,
  filterGuardrailCards,
  guardrailCards,
  type GuardrailCardData,
  type GuardrailTypeFilter,
} from "./guardrail-cards";
import { GUARDRAILS_SECTION, guardrailDetailHref, guardrailNewHref } from "./guardrail-links";

const GUARDRAILS_HELP =
  "A guardrail is a permission or a hook that every provider Kaya delivers to enforces where it can.";

/** The session wall's grid. */
const GRID = "grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-3";

/** The type filter, kept in the URL so a reload shows the same cards. */
const guardrailParams = {
  type: parseAsStringEnum<GuardrailTypeFilter>([...GUARDRAIL_TYPE_FILTERS]).withDefault("ALL"),
};

function versionIdsOf(files: readonly ScopeFile[]): string[] {
  return [...new Set(files.map((file: ScopeFile) => file.versionId))];
}

function GuardrailsView({ ready }: { ready: ReadyScope }) {
  const current = useCurrentQuery();
  const [{ type }, setParams] = useQueryStates(guardrailParams);
  const [search, setSearch] = useState("");
  const files = GUARDRAILS_SECTION.files(ready.files);
  const versionIds = versionIdsOf(files);
  const tooMany = versionIds.length > GUARDRAIL_VERSIONS_MAX;
  const query = useGuardrails(versionIds);
  const cards = guardrailCards(files, query.data?.data ?? []);
  const visible = filterGuardrailCards(cards, search, type);
  // The pack an edit changes; null in a repository scope, which is read only.
  const target = ready.edit?.target ?? editTarget(ready.scope, ready.owners);
  const start = target === null ? null : GUARDRAILS_SECTION.newStart(mountRefOf(target));
  const create =
    target !== null && start !== null ? (
      <NewFileButton
        ready={ready}
        newHref={guardrailNewHref}
        label="New guardrail"
        help={GUARDRAILS_HELP}
      />
    ) : null;
  const loading = files.length > 0 && !tooMany && query.isPending;

  return (
    <div className="flex flex-col gap-4">
      <ListToolbar
        tabs={
          <Tabs
            value={type}
            onValueChange={(value: string) => {
              const next = GUARDRAIL_TYPE_FILTERS.find((id: GuardrailTypeFilter) => id === value);
              if (next) void setParams({ type: next });
            }}
          >
            <TabsList aria-label="Guardrail type">
              {GUARDRAIL_TYPE_FILTERS.map((id: GuardrailTypeFilter) => (
                <TabsTrigger key={id} value={id}>
                  {TYPE_FILTER_LABELS[id]}
                </TabsTrigger>
              ))}
            </TabsList>
          </Tabs>
        }
        filter={ready.inheritedFilter}
        search={{
          value: search,
          onChange: setSearch,
          label: "Search guardrails",
          placeholder: "Search by name, path, description or pattern",
        }}
        create={create}
      />
      {query.error !== null && (
        <LoadError
          title="Could not load the guardrails"
          message={describeError(query.error)}
          onRetry={() => void query.refetch()}
        />
      )}
      {tooMany && (
        <p className="text-muted-foreground text-sm">
          These files come from more than {GUARDRAIL_VERSIONS_MAX} versions, more than Kaya
          describes at once, so the cards show their paths only.
        </p>
      )}
      {loading ? (
        <TableLoading label="Loading guardrails" />
      ) : visible.length === 0 ? (
        <ListEmptyState
          filtered={cards.length > 0}
          onClearFilters={() => {
            setSearch("");
            void setParams({ type: "ALL" });
          }}
          create={create}
          labels={{
            emptyTitle: "No guardrails yet",
            emptyDescription: "This scope delivers no guardrails.",
            filteredTitle: "No guardrail matches",
            filteredDescription: "No guardrails match the search or the type.",
            clearFilters: CLEAR_FILTERS_LABEL,
          }}
        />
      ) : (
        <ul className={GRID} aria-label="Guardrails">
          {visible.map((card: GuardrailCardData) => (
            <li key={card.file.path}>
              <GuardrailCard
                card={card}
                ready={ready}
                href={guardrailDetailHref(card.file.path, current)}
              />
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

/** The guardrails of a scope as cards: the permissions and hooks no child pack or repository can override. */
export function GuardrailsPage() {
  return (
    <ScopePage title={GUARDRAILS_SECTION.title} description={GUARDRAILS_SECTION.description}>
      {(ready: ReadyScope) => <GuardrailsView ready={ready} />}
    </ScopePage>
  );
}
