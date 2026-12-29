import { useTranslations } from "next-intl";
import { useRef, useState } from "react";

import { Button } from "@oba/ui/sky/button";
import { showHiddenCharacters } from "@/components/common/markdown-blocks";
import { ConfirmDialog } from "@/components/ui/confirm-dialog";
import { useIdentity } from "@/lib/identity/identity-context";

import { useDutyAction, type DutyAction } from "../hooks/use-duties";
import type { DutyDetailResponse } from "../schemas";
import { useDutyErrorText, useDutyTimes } from "./duty-parts";

const ACTIONS = ["start", "stop"] as const;

/** A paused duty offers both: a person may resume it, or end it for good. */
const OFFERED = { ACTIVE: ["stop"], PAUSED: ACTIONS, STOPPED: ["start"] } as const;

/** Start and Stop for an admin or owner, each sent only after its confirmation. */
export function DutyActions({ duty }: { duty: DutyDetailResponse }) {
  const t = useTranslations("duties");
  const { can } = useIdentity();
  const { mutateAsync } = useDutyAction();
  const errorText = useDutyErrorText();
  const timesOf = useDutyTimes();
  const group = useRef<HTMLDivElement>(null);
  // Holds the duty as it was on opening: whoever starts it approves what they read, nothing newer.
  const [opened, setOpened] = useState<{ action: DutyAction; duty: typeof duty } | null>(null);
  if (!can("ADMIN")) return null;

  const shown = opened?.duty ?? duty;
  const texts = {
    name: showHiddenCharacters(shown.name),
    agent: showHiddenCharacters(shown.agent.name?.trim() || t("unnamedAgent")),
    runs: shown.maxRunsPerDay,
    tickets: shown.maxTicketStartsPerWeek,
    ...timesOf(shown.startTime),
  };

  return (
    <div
      ref={group}
      role="group"
      tabIndex={-1}
      aria-label={t("actions.label")}
      className="flex flex-wrap gap-2"
    >
      {OFFERED[duty.status].map((action) => (
        <Button key={action} variant="outline" onClick={() => setOpened({ action, duty })}>
          {t(`actions.${action}.button`)}
        </Button>
      ))}
      {/* Beside the buttons: a reload can remove a button, but not the dialog it opened. */}
      {ACTIONS.map((action) => (
        <ConfirmDialog
          key={action}
          open={opened?.action === action}
          onOpenChange={(open) => {
            // A late answer closes only its own dialog, not the other one opened since.
            if (!open) setOpened((current) => (current?.action === action ? null : current));
          }}
          onCloseAutoFocus={(event) => {
            // The button that opened the dialog may be gone by now.
            event.preventDefault();
            group.current?.focus();
          }}
          title={t(`actions.${action}.title`, texts)}
          description={<p className="break-words">{t(`actions.${action}.description`, texts)}</p>}
          confirmLabel={t(`actions.${action}.button`)}
          cancelLabel={t("actions.goBack")}
          destructive={action === "stop"}
          onConfirm={async () => {
            try {
              await mutateAsync({ action, duty: shown });
            } catch (failure: unknown) {
              throw new Error(errorText(failure));
            }
          }}
        />
      ))}
    </div>
  );
}
