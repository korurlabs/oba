import { useTranslations } from "next-intl";

import { agentRunErrorText } from "../lib/agent-run-errors";

/** A refused request, shown next to the control that sent it. */
export function AgentRunError({ error, title }: { error: unknown; title?: string }) {
  const t = useTranslations("agentRuns.errors");
  const tApi = useTranslations("apiErrors");
  const text = agentRunErrorText(t, tApi, error);
  return (
    <p className="text-error text-sm" role="alert">
      {title ? `${title} ${text}` : text}
    </p>
  );
}
