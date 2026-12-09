"use client";

import { useState, type ReactNode } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { parseAsStringEnum, useQueryStates } from "nuqs";

import { InfoTip } from "@oba/ui/sky/info-tip";
import { ListEmptyState, LoadError } from "@oba/ui/sky/page-states";
import { CLEAR_FILTERS_LABEL } from "@/components/common/list-parts";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@oba/ui/sky/tabs";
import { HookGuardrailsTab } from "@/features/guardrails/components/hook-guardrails-table";
import { ScopePage, type ReadyScope } from "@/features/scope/components";
import { ListToolbar, NewButton } from "@/features/scope/components/list-toolbar";
import { mountRefOf } from "@/features/scope/components/mount-paths";
import { editTarget } from "@/features/scope/components/scope-data";
import {
  RULE_TAB_IDS,
  RULE_TABS,
  filesForTab,
  type RuleTab,
} from "@/features/scope/components/scope-files";
import { useEditSource } from "@/features/versions/hooks/use-change-write";
import { describeError } from "@/lib/api/error-text";

import { RULE_KIND_VERSIONS_MAX, useRuleTabKind } from "../hooks/use-rule-kinds";
import { RULE_NEW_LABELS, RULES_DESCRIPTION, newFileStart, ruleNewHref } from "./rule-links";
import { filterRuleRows, ruleTabRows, tabVersionIds } from "./rule-rows";
import { RulesHelp } from "./rules-help";
import { RulesTable } from "./rules-table";

/** The open tab, kept in the URL so a link and the detail page's back link open the same tab. */
const ruleParams = {
  tab: parseAsStringEnum<RuleTab>(RULE_TAB_IDS).withDefault("rules"),
};

const NO_VERSIONS: readonly string[] = [];

/**
 * "+ New file": opens the new-file page. Nothing is written until the member
 * submits the file, so no change is opened first; while a change of another
 * pack is open the button is disabled.
 */
export function NewFileButton({
  ready,
  newHref,
  label = "New file",
  help,
}: {
  ready: ReadyScope;
  newHref: (current: URLSearchParams) => string;
  label?: string;
  /** What the button creates, shown in its tooltip. */
  help?: ReactNode;
}) {
  const router = useRouter();
  const searchParams = useSearchParams();
  const source = useEditSource(ready);

  return (
    <NewButton
      label={label}
      help={help}
      lockedBy={source?.kind === "locked" ? source.openPackName : null}
      disabled={source === null}
      onClick={() => router.push(newHref(new URLSearchParams(searchParams.toString())))}
    />
  );
}

function tabNoun(label: string): string {
  return label === "AGENTS.md" ? "AGENTS.md" : label.toLowerCase();
}

function RulesView({ ready }: { ready: ReadyScope }) {
  const [{ tab }, setParams] = useQueryStates(ruleParams);
  const [search, setSearch] = useState("");
  // The Hooks tab lists the hook guardrails, not the scripts' kind rows.
  const versionIds = tab === "hooks" ? NO_VERSIONS : tabVersionIds(ready.files, tab);
  const tabKind = useRuleTabKind(tab, versionIds);
  const rows = ruleTabRows(ready.files, tab, tabKind.kind);
  const visible = filterRuleRows(rows, search);
  // The pack an edit changes; null in a repository scope, which is read only.
  const target = ready.edit?.target ?? editTarget(ready.scope, ready.owners);
  const start = target === null ? null : newFileStart(tab, mountRefOf(target));
  const create =
    target !== null && start !== null ? (
      <NewFileButton
        ready={ready}
        label={RULE_NEW_LABELS[tab]}
        newHref={(current: URLSearchParams) => ruleNewHref(tab, current)}
      />
    ) : null;

  return (
    <Tabs
      value={tab}
      onValueChange={(value: string) => {
        const next = RULE_TAB_IDS.find((id: RuleTab) => id === value);
        if (next) void setParams({ tab: next });
      }}
    >
      <ListToolbar
        tabs={
          <TabsList>
            {RULE_TABS.map((entry) => (
              <TabsTrigger key={entry.id} value={entry.id}>
                {entry.label}
                <span className="text-muted-foreground text-xs">
                  {filesForTab(ready.files, entry.id).length}
                </span>
              </TabsTrigger>
            ))}
          </TabsList>
        }
        filter={ready.inheritedFilter}
        search={{
          value: search,
          onChange: setSearch,
          label: tab === "hooks" ? "Search hooks" : "Search files",
          placeholder:
            tab === "hooks"
              ? "Search by event, when it runs, script or provider"
              : "Search by path, title or description",
        }}
        create={create}
      />
      {RULE_TABS.map((entry) => (
        <TabsContent key={entry.id} value={entry.id}>
          {entry.id !== tab ? null : (
            <div className="flex flex-col gap-4">
              {target !== null && start === null && (
                <p className="text-muted-foreground text-sm">
                  A pack mounted in a folder cannot add hooks: they run on every developer&apos;s
                  machine, so they stay with the packs at the repository root.
                </p>
              )}
              {entry.id === "hooks" ? (
                <HookGuardrailsTab
                  ready={ready}
                  search={search}
                  onClearSearch={() => setSearch("")}
                  create={create}
                />
              ) : (
                <>
                  {tabKind.error !== null && tabKind.kind === null && (
                    <LoadError
                      title={`Could not load the ${entry.label === "AGENTS.md" ? "AGENTS.md files" : entry.label.toLowerCase()}`}
                      message={describeError(tabKind.error)}
                      onRetry={tabKind.refetch}
                    />
                  )}
                  {versionIds.length > RULE_KIND_VERSIONS_MAX && (
                    <p className="text-muted-foreground text-sm">
                      These files come from more than {RULE_KIND_VERSIONS_MAX} versions, more than
                      Kaya describes at once, so the list shows their paths only.
                    </p>
                  )}
                  {visible.length === 0 ? (
                    <ListEmptyState
                      filtered={rows.length > 0}
                      onClearFilters={() => setSearch("")}
                      create={create}
                      labels={{
                        emptyTitle: `No ${tabNoun(entry.label)} yet`,
                        emptyDescription: `This scope delivers no ${tabNoun(entry.label)}.`,
                        filteredTitle: `No ${tabNoun(entry.label)} match`,
                        filteredDescription: `No ${tabNoun(entry.label)} match the search.`,
                        clearFilters: CLEAR_FILTERS_LABEL,
                      }}
                    />
                  ) : (
                    <RulesTable tab={entry.id} rows={visible} ready={ready} />
                  )}
                </>
              )}
            </div>
          )}
        </TabsContent>
      ))}
    </Tabs>
  );
}

/** The rules, `AGENTS.md`, roles, subagents, workflows, templates and hooks of a scope. */
export function RulesPage() {
  return (
    <ScopePage
      title="Rules"
      description={
        <div className="text-muted-foreground flex items-center gap-2">
          <p>{RULES_DESCRIPTION}</p>
          <InfoTip label="What is a rule?" contentClassName="max-w-sm">
            <RulesHelp />
          </InfoTip>
        </div>
      }
    >
      {(ready: ReadyScope) => <RulesView ready={ready} />}
    </ScopePage>
  );
}
