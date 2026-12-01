"use client";

import { useTranslations } from "next-intl";
import { AlertCircle } from "lucide-react";
import { InlineAlert } from "@/components/ui/inline-alert";
import { agentWorkErrorMessage, type AgentWorkAction } from "../lib/agent-work-errors";

/** The words for a failed `action`: the panel's own when it knows the refusal, else the server's message. */
export function useAgentWorkErrorText() {
  const t = useTranslations("agentWork");
  const tKazan = useTranslations("kazan");
  return (error: Error, action: AgentWorkAction): string => {
    const message = agentWorkErrorMessage(error, action);
    if (!message) return error.message;
    return "agentKey" in message ? tKazan(message.agentKey as never) : t(message.key as never);
  };
}

/** A failed request, shown next to the control that sent it. */
export function AgentWorkError({ error, action, title }: { error: Error; action: AgentWorkAction; title?: string }) {
  const errorText = useAgentWorkErrorText();
  const text = errorText(error, action);
  return (
    <InlineAlert
      variant="danger"
      className="items-start"
      icon={<AlertCircle />}
      description={
        title ? (
          <div className="space-y-1">
            <p className="text-foreground font-medium">{title}</p>
            <p>{text}</p>
          </div>
        ) : (
          text
        )
      }
    />
  );
}
