import type { useTranslations } from "next-intl";

import { describeError, type ApiErrorTranslator } from "@/lib/api/error-text";
import { SkillsApiError } from "@/lib/api/errors";

import { AGENT_RUN_ERROR_CODES, type AgentRunErrorName } from "../schemas";

/** The translator of the `agentRuns.errors` messages, the words of {@link agentRunErrorText}. */
export type AgentRunErrorTranslator = ReturnType<typeof useTranslations<"agentRuns.errors">>;

/** Each known code to the name of its words in the `agentRuns.errors` messages. */
const CODE_NAMES: ReadonlyMap<string, AgentRunErrorName> = new Map(
  (Object.entries(AGENT_RUN_ERROR_CODES) as [AgentRunErrorName, string][]).map(
    ([name, code]: [AgentRunErrorName, string]) => [code, name]
  )
);

/**
 * The words for a failed request. They follow the error code, never the HTTP
 * status alone: one status carries several refusals, such as 409 for an
 * open run and for a ticket outside TODO. A code this page does not know
 * reads as every other refusal in Skills reads.
 */
export function agentRunErrorText(
  t: AgentRunErrorTranslator,
  tApi: ApiErrorTranslator,
  error: unknown
): string {
  if (error instanceof SkillsApiError && error.code !== null) {
    const name = CODE_NAMES.get(error.code);
    if (name !== undefined) return t(name);
  }
  return describeError(tApi, error);
}
