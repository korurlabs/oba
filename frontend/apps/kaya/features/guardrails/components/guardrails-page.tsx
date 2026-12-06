"use client";

import { useState } from "react";

import { ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { CLEAR_FILTERS_LABEL } from "@/components/common/list-parts";
import { NewFileButton } from "@/features/rules/components/rules-page";
import { ScopePage, type ReadyScope } from "@/features/scope/components";
import { ListToolbar } from "@/features/scope/components/list-toolbar";
import { mountRefOf } from "@/features/scope/components/mount-paths";
import { editTarget } from "@/features/scope/components/scope-data";
import { useCurrentQuery } from "@/features/rules/components/file-detail";
import { describeError } from "@/lib/api/error-text";

import { GUARDRAIL_VERSIONS_MAX, useGuardrails } from "../hooks/use-guardrails";
import type { GuardrailType } from "../schemas";
import { GuardrailCard } from "./guardrail-card";
import {
  cardsOfType,
  filterGuardrailCards,
  guardrailCards,
  versionIdsOf,
  type GuardrailCardData,
} from "./guardrail-cards";
import { guardrailDetailHref, guardrailNewHref, guardrailsSection } from "./guardrail-links";

const GUARDRAILS_HELP =
  "A guardrail is a permission or a hook that every provider Kaya delivers to enforces where it can.";

/** The session wall's grid. */
const GRID = "grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-3";

function GuardrailsView({ type, ready }: { type: GuardrailType; ready: ReadyScope }) {
  const current = useCurrentQuery();
  const [search, setSearch] = useState("");
  const section = guardrailsSection(type);
  const files = section.files(ready.files);
  const versionIds = versionIdsOf(files);
  const tooMany = versionIds.length > GUARDRAIL_VERSIONS_MAX;
  const query = useGuardrails(versionIds);
  const cards = cardsOfType(guardrailCards(files, query.data?.data ?? []), type);
  const visible = filterGuardrailCards(cards, search);
  // The pack an edit changes; null in a repository scope, which is read only.
  const target = ready.edit?.target ?? editTarget(ready.scope, ready.owners);
  const start = target === null ? null : section.newStart(mountRefOf(target));
  const create =
    target !== null && start !== null ? (
      <NewFileButton
        ready={ready}
        newHref={(next: URLSearchParams) => guardrailNewHref(type, next)}
        label="New guardrail"
        help={GUARDRAILS_HELP}
      />
    ) : null;
  const loading = files.length > 0 && !tooMany && query.isPending;
  const noun = section.title.toLowerCase();

  return (
    <div className="flex flex-col gap-4">
      <ListToolbar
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
          onClearFilters={() => setSearch("")}
          create={create}
          labels={{
            emptyTitle: `No ${noun} yet`,
            emptyDescription: `This scope delivers no ${noun}.`,
            filteredTitle: `No ${noun} match`,
            filteredDescription: `No ${noun} match the search.`,
            clearFilters: CLEAR_FILTERS_LABEL,
          }}
        />
      ) : (
        <ul className={GRID} aria-label={section.title}>
          {visible.map((card: GuardrailCardData) => (
            <li key={card.file.path}>
              <GuardrailCard
                card={card}
                ready={ready}
                href={guardrailDetailHref(type, card.file.path, current)}
              />
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

/**
 * The guardrails of one type in a scope as cards, the permissions or the
 * hooks no child pack or repository can override, with the cards whose type
 * is not known yet.
 */
export function GuardrailsPage({ type }: { type: GuardrailType }) {
  const section = guardrailsSection(type);
  return (
    <ScopePage title={section.title} description={section.description}>
      {(ready: ReadyScope) => <GuardrailsView type={type} ready={ready} />}
    </ScopePage>
  );
}
