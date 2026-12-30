import type { UseQueryResult } from "@tanstack/react-query";
import { useTranslations } from "next-intl";
import type { RefObject } from "react";

import { Button } from "@oba/ui/sky/button";
import { Field, NativeSelect } from "@oba/ui/sky/field";
import { showHiddenCharacters } from "@/components/common/markdown-blocks";
import { useAgents } from "@/features/machines/hooks/use-machines";
import { useAppAccess } from "@/features/members/hooks/use-members";
import { useAllRepositories } from "@/features/repositories/hooks/use-repositories";
import { describeError } from "@/lib/api/error-text";
import { SKILLS_APP } from "@/lib/identity/schemas";

import type { DutyDetailResponse } from "../schemas";

const LABELS = {
  agentUserId: "fields.agent",
  namedUserId: "fields.namedUser",
  repositoryId: "fields.repository",
} as const;

type Reference = DutyDetailResponse["agent"];

/** An entry of a list; the server refuses a duty with one that is not `allowed`. */
type Choice = Reference & { allowed: boolean };

export type DutyChoiceFieldProps = {
  /** The chosen id, or an empty text while nothing is chosen. */
  value: string;
  onChange: (id: string) => void;
  /** Why the form refused this choice. */
  error?: string;
  /** What the opened duty holds; a new duty has none. */
  opened?: Reference;
  selectRef: RefObject<HTMLSelectElement | null>;
};

/**
 * The allowed choices by name, and always the opened and the chosen one: without its
 * option the select would show another choice than the one the form saves.
 */
function choiceOptions(
  choices: readonly Choice[],
  opened: Reference | undefined,
  value: string,
  unnamed: string
) {
  const names = new Map<string, string | null>();
  if (value !== "") names.set(value, null);
  if (opened) names.set(opened.id, opened.name);
  for (const { id, name, allowed } of choices) {
    if (allowed || names.has(id)) names.set(id, name);
  }
  return [...names]
    .map(([id, name]) => ({ id, name: showHiddenCharacters(name?.trim() || unnamed) }))
    .sort((left, right) => left.name.localeCompare(right.name));
}

function ChoiceField({
  field,
  query,
  choices = [],
  value,
  onChange,
  error,
  opened,
  selectRef,
}: DutyChoiceFieldProps & {
  field: keyof typeof LABELS;
  query: Pick<UseQueryResult, "data" | "error" | "isPending" | "refetch">;
  choices?: Choice[];
}) {
  const t = useTranslations("duties");
  const tApi = useTranslations("apiErrors");
  const tGate = useTranslations("identityGate");
  const loaded = query.data !== undefined;
  const empty = loaded && !choices.some((choice) => choice.allowed);
  const placeholder = loaded ? t(`form.${field}.choose`) : t("form.notLoaded");
  return (
    <div className="flex min-w-0 flex-col gap-1.5">
      <Field label={t(LABELS[field])} error={error} hint={empty && t(`form.${field}.empty`)}>
        <NativeSelect
          ref={selectRef}
          value={value}
          aria-invalid={error !== undefined}
          onChange={(event) => onChange(event.target.value)}
        >
          <option value="">{query.isPending ? t("loading") : placeholder}</option>
          {choiceOptions(choices, opened, value, t(`form.${field}.unnamed`)).map((option) => (
            <option key={option.id} value={option.id}>
              {option.name}
            </option>
          ))}
        </NativeSelect>
      </Field>
      {/* Outside the label, which must not hold a button. A failed reload shows here too. */}
      {query.error !== null && (
        <div className="flex flex-wrap items-center gap-2">
          <p className="text-warning-text min-w-0 text-sm break-words" role="status">
            {t(`form.${field}.failed`, { reason: describeError(tApi, query.error) })}
          </p>
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={() => {
              // The button disappears with the failure, and would take the focus with it.
              selectRef.current?.focus();
              void query.refetch();
            }}
          >
            {tGate("tryAgain")}
          </Button>
        </div>
      )}
    </div>
  );
}

/** The agent that works on the duty: an active one that may open Skills. */
export function DutyAgentField(props: DutyChoiceFieldProps) {
  const query = useAgents();
  const choices = query.data?.data?.map((agent) => ({
    ...agent,
    allowed: agent.status === "ACTIVE" && agent.apps?.includes(SKILLS_APP) === true,
  }));
  return <ChoiceField {...props} field="agentUserId" query={query} choices={choices} />;
}

/** The person who is told about problems: one who may open Skills. */
export function DutyPersonField(props: DutyChoiceFieldProps) {
  const query = useAppAccess();
  const choices = query.data?.data?.map(({ userId, fullName, apps }) => ({
    id: userId,
    name: fullName,
    allowed: apps.includes(SKILLS_APP),
  }));
  return <ChoiceField {...props} field="namedUserId" query={query} choices={choices} />;
}

/** The repository the duty works in: one that is not archived. */
export function DutyRepositoryField(props: DutyChoiceFieldProps) {
  const query = useAllRepositories();
  const choices = query.data?.data?.map((repository) => ({
    ...repository,
    allowed: repository.status === "ACTIVE",
  }));
  return <ChoiceField {...props} field="repositoryId" query={query} choices={choices} />;
}
