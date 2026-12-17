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
  columnValueTotal,
  stageSelectFocusTarget,
  type StageSelectMove,
} from "../lib/battlefield";
import { hasSignal, sortBySignal, type BattlefieldSignal } from "../lib/battlefield-overview";
import type { PipelineStage, RelationListItem } from "../schemas";
import { RelationBattlefieldCard } from "./relation-battlefield-card";
import { useStageValueText } from "./battlefield-stage-tile";

/** What the drawer lists: the relations at one stage, or the leads one signal points at. */
export type BattlefieldSelection =
  { kind: "stage"; stage: PipelineStage } | { kind: "signal"; signal: BattlefieldSignal };

/** Whether a relation is part of the selection, as the tile or list that opened it counts it. */
function isSelected(
  relation: RelationListItem,
  selection: BattlefieldSelection,
  now: Date
): boolean {
  return selection.kind === "stage"
    ? relation.stage === selection.stage
    : hasSignal(relation, selection.signal, now);
}

/** Stages are upper case and signals lower case, so one string tells two selections apart. */
function selectionKey(selection: BattlefieldSelection | null): string | null {
  return selection === null
    ? null
    : selection.kind === "stage"
      ? selection.stage
      : selection.signal;
}

interface BattlefieldDrawerProps {
  /** The stage or signal whose relations are listed; null closes the drawer. */
  selection: BattlefieldSelection | null;
  /** The relations on the battlefield for the owner filter, as the cache holds them after each move. */
  relations: readonly RelationListItem[];
  /** The time quiet leads are measured against, the same as the tiles and lists use. */
  now: Date;
  onClose: () => void;
}

/**
 * The relations of one stage or signal, where each lead is moved with its stage select.
 * A lead moved away stays in the list with its new stage until the drawer
 * closes, so the user sees where it went and focus stays on its card instead
 * of falling to the page; the tiles behind update at once. A move the
 * battlefield refuses (a lead onto Direct) sends nothing and says why, and
 * every move is announced to screen readers.
 */
export function BattlefieldDrawer({ selection, relations, now, onClose }: BattlefieldDrawerProps) {
  const t = useTranslations("relations");
  const valueText = useStageValueText();
  const changeStage = useChangeRelationStage();
  const [movedIds, setMovedIds] = useState<ReadonlySet<string>>(new Set());
  const [announcement, setAnnouncement] = useState("");
  // A ref, not state: it is only read once the battlefield shows the move.
  const stageSelectMove = useRef<StageSelectMove | null>(null);

  // The sheet slides out for a moment after the stage is cleared, so it keeps
  // showing the last opened stage or signal until it is gone instead of going
  // blank. A drawer opened again starts with only its own relations.
  const [requested, setRequested] = useState(selection);
  const [shown, setShown] = useState(selection);
  if (selectionKey(requested) !== selectionKey(selection)) {
    setRequested(selection);
    if (selection !== null) {
      setShown(selection);
      setMovedIds(new Set());
    }
  }

  const selected = useMemo(
    () => (shown === null ? [] : relations.filter((relation) => isSelected(relation, shown, now))),
    [relations, shown, now]
  );
  const listed = useMemo(() => {
    if (shown === null) return [];
    const kept = relations.filter(
      (relation) => isSelected(relation, shown, now) || movedIds.has(relation.id)
    );
    return shown.kind === "signal" ? sortBySignal(kept, shown.signal) : kept;
  }, [relations, shown, now, movedIds]);

  // The sheet has no trigger of its own, so Radix would drop the focus on the
  // page body when it closes; the tile that opened it gets the focus back.
  const opener = useRef<HTMLElement | null>(null);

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
    <Sheet open={selection !== null} onOpenChange={(open) => !open && onClose()}>
      <SheetContent
        className="flex w-full flex-col gap-0 sm:max-w-md"
        onOpenAutoFocus={() => {
          opener.current =
            document.activeElement instanceof HTMLElement ? document.activeElement : null;
        }}
        onCloseAutoFocus={(event) => {
          if (opener.current === null) return;
          event.preventDefault();
          opener.current.focus();
          opener.current = null;
        }}
      >
        <SheetHeader>
          <SheetTitle>
            {shown === null
              ? ""
              : shown.kind === "stage"
                ? t(`stages.${shown.stage}`)
                : t(`battlefield.act.${shown.signal}`)}
          </SheetTitle>
          <SheetDescription className="tabular-nums">
            {shown === null
              ? ""
              : `${t("battlefield.columnCount", { count: selected.length })} · ${valueText(columnValueTotal(selected))}`}
          </SheetDescription>
          {shown?.kind === "stage" && (
            <Button asChild variant="outline" size="sm" className="self-start">
              <Link href={{ pathname: "/relations", query: { stage: shown.stage } }}>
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
              {shown?.kind === "signal" ? t("battlefield.act.none") : t("battlefield.drawerEmpty")}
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
