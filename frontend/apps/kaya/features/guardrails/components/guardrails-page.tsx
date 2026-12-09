"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";

import { ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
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

/** The session wall's grid. */
const GRID = "grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-3";

function GuardrailsView({ type, ready }: { type: GuardrailType; ready: ReadyScope }) {
  const t = useTranslations("guardrails");
  const tApi = useTranslations("apiErrors");
  const tList = useTranslations("listParts");
  const current = useCurrentQuery();
  const [search, setSearch] = useState("");
  const section = guardrailsSection(t, type);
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
        label={t("newGuardrail")}
        help={t("help")}
      />
    ) : null;
  const loading = files.length > 0 && !tooMany && query.isPending;

  return (
    <div className="flex flex-col gap-4">
      <ListToolbar
        filter={ready.inheritedFilter}
        search={{
          value: search,
          onChange: setSearch,
          label: t("search"),
          placeholder: t("searchPlaceholder"),
        }}
        create={create}
      />
      {query.error !== null && (
        <LoadError
          title={t("loadFailed")}
          message={describeError(tApi, query.error)}
          onRetry={() => void query.refetch()}
        />
      )}
      {tooMany && (
        <p className="text-muted-foreground text-sm">
          {t("tooManyVersions", { max: GUARDRAIL_VERSIONS_MAX })}
        </p>
      )}
      {loading ? (
        <TableLoading label={t("loading")} />
      ) : visible.length === 0 ? (
        <ListEmptyState
          filtered={cards.length > 0}
          onClearFilters={() => setSearch("")}
          create={create}
          labels={{
            emptyTitle: t(`types.${type}.emptyTitle`),
            emptyDescription: t(`types.${type}.emptyDescription`),
            filteredTitle: t(`types.${type}.filteredTitle`),
            filteredDescription: t(`types.${type}.filteredDescription`),
            clearFilters: tList("clearFilters"),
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
  const t = useTranslations("guardrails");
  const section = guardrailsSection(t, type);
  return (
    <ScopePage title={section.title} description={section.description}>
      {(ready: ReadyScope) => <GuardrailsView type={type} ready={ready} />}
    </ScopePage>
  );
}
