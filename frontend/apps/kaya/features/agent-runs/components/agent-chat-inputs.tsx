"use client";

import { useTranslations } from "next-intl";

import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@oba/ui/sky/card";
import { showHiddenCharacters } from "@/components/common/markdown-blocks";
import type { PlanChatInputResponse } from "@/features/plans/schemas";
import { dateTimeText } from "@/lib/format-time";

/**
 * What people asked of the agent about the ticket in Updates, oldest first,
 * as the server kept it. The agent's next plan run reads these words, so the
 * person who decides the plan sees them and not only the model's summary.
 * Anyone in the thread wrote them, so they render as plain text with hidden
 * characters as markers, never as Markdown or HTML. Without input it renders
 * nothing.
 */
export function AgentChatInputs({ inputs }: { inputs: readonly PlanChatInputResponse[] }) {
  const t = useTranslations("agentRuns.chatInputs");
  const tTime = useTranslations("time");
  if (inputs.length === 0) return null;
  return (
    <Card className="gap-3" aria-label={t("title")}>
      <CardHeader>
        <CardTitle className="text-base">{t("title")}</CardTitle>
        <CardDescription>{t("description")}</CardDescription>
      </CardHeader>
      <CardContent>
        <ol className="flex flex-col gap-3">
          {inputs.map((input: PlanChatInputResponse, index: number) => (
            // The server sends no id; the list is replaced whole on every read.
            <li key={index} className="flex flex-col gap-1.5 rounded-md border p-3">
              <div className="flex flex-wrap items-center gap-2 text-sm">
                <span className="font-medium">{showHiddenCharacters(input.authorName)}</span>
                <span className="text-muted-foreground text-xs">{dateTimeText(tTime, input.givenAt)}</span>
              </div>
              <p className="text-sm break-words whitespace-pre-wrap">
                {showHiddenCharacters(input.text)}
              </p>
            </li>
          ))}
        </ol>
      </CardContent>
    </Card>
  );
}
