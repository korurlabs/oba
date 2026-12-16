"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { ArrowRight } from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@oba/ui/sky/sheet";
import { useChangeRelationStage } from "../hooks/use-relations";
import {
  battlefieldCardLinkId,
  battlefieldDropRefusal,
  battlefieldStageSelectId,
  stageSelectFocusTarget,
  type StageSelectMove,
} from "../lib/battlefield";
import type { StageSummary } from "../lib/battlefield-overview";
import type { PipelineStage, RelationListItem } from "../schemas";
import { RelationBattlefieldCard } from "./relation-battlefield-card";
import { useStageValueText } from "./battlefield-stage-tile";

interface BattlefieldDrawerProps {
  /** The stage whose relations are listed; null closes the drawer. */
  stage: PipelineStage | null;
  summary: StageSummary | null;
  /** Every relation on the battlefield, as the cache holds it after each move. */
  relations: readonly RelationListItem[];
  onClose: () => void;
}

/**
 * The relations of one stage, where each lead is moved with its stage select.
 * A lead moved away stays in the list with its new stage until the drawer
 * closes, so the user sees where it went and focus stays on its card instead
 * of falling to the page; the tiles behind update at once. A move the
 * battlefield refuses (a lead onto Direct) sends nothing and says why, and
 * every move is announced to screen readers.
 */
export function BattlefieldDrawer({ stage, summary, relations, onClose }: BattlefieldDrawerProps) {
  const t = useTranslations("relations");
  const valueText = useStageValueText();
  const changeStage = useChangeRelationStage();
  const [movedIds, setMovedIds] = useState<ReadonlySet<string>>(new Set());
  const [announcement, setAnnouncement] = useState("");
  // A ref, not state: it is only read once the battlefield shows the move.
  const stageSelectMove = useRef<StageSelectMove | null>(null);

  // A drawer opened on another stage starts with only that stage's relations.
  const [shownStage, setShownStage] = useState(stage);
  if (shownStage !== stage) {
    setShownStage(stage);
    setMovedIds(new Set());
  }

  const listed = useMemo(
    () => relations.filter((relation) => relation.stage === stage || movedIds.has(relation.id)),
    [relations, stage, movedIds]
  );

  // A move to Closed (won) turns the card into a customer, whose card has no
  // select; without this, focus falls to the page and the keyboard user is lost.
  useEffect(() => {
    const move = stageSelectMove.current;
    if (!move) return;
    const target = stageSelectFocusTarget(relations, move);
    if (target === "wait") return;
    stageSelectMove.current = null;
    if (target === "select") {
      document.getElementById(battlefieldStageSelectId(move.relationId))?.focus();
    } else if (target === "link") {
      document.getElementById(battlefieldCardLinkId(move.relationId))?.focus();
    }
  }, [relations]);

  const handleMove = useCallback(
    (relation: RelationListItem, next: PipelineStage) => {
      if (relation.stage === next) return;
      const refusal = battlefieldDropRefusal(relation, next);
      if (refusal !== null) {
        toast.info(t(`battlefield.dropRefused.${refusal}`, { name: relation.name }));
        return;
      }
      stageSelectMove.current = { relationId: relation.id, stage: next };
      setMovedIds((current) => new Set(current).add(relation.id));
      setAnnouncement(t("battlefield.moved", { name: relation.name, stage: t(`stages.${next}`) }));
      changeStage.mutate(
        { relationId: relation.id, stage: next, name: relation.name },
        {
          onSettled: () => {
            // A move the battlefield never showed leaves nothing for focus to follow.
            const pending = stageSelectMove.current;
            if (pending?.relationId === relation.id && pending.stage === next) {
              stageSelectMove.current = null;
            }
          },
        }
      );
    },
    [changeStage, t]
  );

  return (
    <Sheet open={stage !== null} onOpenChange={(open) => !open && onClose()}>
      <SheetContent className="flex w-full flex-col gap-0 sm:max-w-md">
        <SheetHeader>
          <SheetTitle>{stage === null ? "" : t(`stages.${stage}`)}</SheetTitle>
          <SheetDescription className="tabular-nums">
            {summary === null
              ? ""
              : `${t("battlefield.columnCount", { count: summary.count })} · ${valueText(summary.value)}`}
          </SheetDescription>
          {stage !== null && (
            <Button asChild variant="outline" size="sm" className="self-start">
              <Link href={{ pathname: "/relations", query: { stage } }}>
                {t("battlefield.openInList")}
                <ArrowRight aria-hidden="true" />
              </Link>
            </Button>
          )}
        </SheetHeader>

        <p className="sr-only" role="status" aria-live="polite">
          {announcement}
        </p>
        <div className="flex-1 overflow-y-auto px-4 pb-4">
          {listed.length === 0 ? (
            <p className="text-muted-foreground py-6 text-center text-sm">
              {t("battlefield.drawerEmpty")}
            </p>
          ) : (
            <ul className="flex flex-col gap-2">
              {listed.map((relation) => (
                <RelationBattlefieldCard
                  key={relation.id}
                  relation={relation}
                  onMove={handleMove}
                />
              ))}
            </ul>
          )}
        </div>
      </SheetContent>
    </Sheet>
  );
}
