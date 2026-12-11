"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useFormatter, useTranslations } from "next-intl";
import { toast } from "sonner";
import { AlertTriangle, Plus } from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { cn } from "@oba/ui/lib/utils";
import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { EmptyState, LoadError } from "@oba/ui/sky/page-states";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { useChangeRelationStage, useRelationBattlefield } from "../hooks/use-relations";
import {
  BATTLEFIELD_COLUMNS,
  battlefieldCardLinkId,
  battlefieldDropRefusal,
  battlefieldStageSelectId,
  columnValueTotal,
  groupBattlefieldByStage,
  stageSelectFocusTarget,
  type StageSelectMove,
} from "../lib/battlefield";
import { relationErrorText } from "../lib/relation-error";
import {
  BATTLEFIELD_MAX_LEADS,
  PipelineStage,
  RelationType,
  type RelationListItem,
} from "../schemas";
import { RelationBattlefieldCard } from "./relation-battlefield-card";

/**
 * The page column of the app shell is as tall as the window below the top bar
 * (3.5rem) less its own vertical padding (3rem, 5rem from lg). From md up the
 * battlefield takes exactly that height, so the board's horizontal scrollbar
 * stays on screen and each column scrolls its own cards, instead of the page
 * growing as tall as the longest column with the scrollbar below the fold.
 */
const BATTLEFIELD_PAGE_CLASS =
  "flex flex-col gap-4 md:h-[calc(100svh-6.5rem)] lg:h-[calc(100svh-8.5rem)]";

/**
 * The board: stacked columns on a phone; from md up a row as tall as the room
 * left under the heading, which scrolls sideways inside itself when the
 * columns do not fit, so the page never does.
 */
const BATTLEFIELD_BOARD_CLASS =
  "flex flex-col gap-4 md:min-h-0 md:flex-1 md:flex-row md:gap-3 md:overflow-x-auto md:pb-2";

/**
 * A stage column: a pale sky lane with rounded corners, the cards white on it.
 * From md up the columns share the board's width but never go below 11rem,
 * which keeps the five open stages side by side on a 1280px screen, and they
 * fill the board's height so the whole lane takes a drop.
 */
const BATTLEFIELD_COLUMN_CLASS =
  "bg-muted/80 flex flex-col rounded-xl border p-2 transition-colors md:min-h-0 md:min-w-44 md:flex-1 md:basis-0";

/**
 * The battlefield: a column for every stage, always shown, with every lead and
 * customer in it, so nothing leaves it. A lead card moves at once and goes
 * back with a message when the server refuses the move; a move to Closed (won)
 * makes the lead a customer and says so. A move the battlefield refuses (a
 * lead onto Direct) sends nothing and says why. Every move is announced to
 * screen readers, and a move made with a card's stage select keeps focus on
 * that card.
 */
export function RelationBattlefieldView() {
  const t = useTranslations("relations");
  const tErrors = useTranslations("errors");
  const format = useFormatter();
  const battlefield = useRelationBattlefield();
  const changeStage = useChangeRelationStage();
  const [draggingId, setDraggingId] = useState<string | null>(null);
  const [dropStage, setDropStage] = useState<PipelineStage | null>(null);
  const [announcement, setAnnouncement] = useState("");
  // A ref, not state: it is only read once the battlefield shows the move.
  const stageSelectMove = useRef<StageSelectMove | null>(null);

  const relations = useMemo(() => battlefield.data?.data ?? [], [battlefield.data?.data]);
  const relationsByStage = useMemo(() => groupBattlefieldByStage(relations), [relations]);
  const dragged = useMemo(
    () => relations.find((candidate) => candidate.id === draggingId) ?? null,
    [relations, draggingId]
  );

  // The moved card renders in another column, so the select that had focus is
  // gone; without this, focus falls to the page and the keyboard user is lost.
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
    (relation: RelationListItem, stage: PipelineStage) => {
      if (relation.stage === stage) return;
      const refusal = battlefieldDropRefusal(relation, stage);
      if (refusal !== null) {
        // The card stays put, so there is no move for focus to follow.
        stageSelectMove.current = null;
        toast.info(t(`battlefield.dropRefused.${refusal}`, { name: relation.name }));
        return;
      }
      setAnnouncement(t("battlefield.moved", { name: relation.name, stage: t(`stages.${stage}`) }));
      changeStage.mutate(
        { relationId: relation.id, stage, name: relation.name },
        {
          onSettled: () => {
            // A move the battlefield never showed leaves nothing for focus to follow.
            const pending = stageSelectMove.current;
            if (pending?.relationId === relation.id && pending.stage === stage) {
              stageSelectMove.current = null;
            }
          },
        }
      );
    },
    [changeStage, t]
  );

  const handleStageSelect = useCallback(
    (relation: RelationListItem, stage: PipelineStage) => {
      if (relation.stage === stage) return;
      stageSelectMove.current = { relationId: relation.id, stage };
      handleMove(relation, stage);
    },
    [handleMove]
  );

  const endDrag = useCallback(() => {
    setDraggingId(null);
    setDropStage(null);
  }, []);

  const handleDrop = (stage: PipelineStage, relationId: string) => {
    const relation = relations.find((candidate) => candidate.id === relationId);
    if (relation) handleMove(relation, stage);
    endDrag();
  };

  return (
    <div className={BATTLEFIELD_PAGE_CLASS}>
      <PageHeading
        title={t("battlefield.title")}
        description={t("battlefield.subtitle")}
        actions={
          <Button asChild>
            <Link href={{ pathname: "/relations/new", query: { type: RelationType.LEAD } }}>
              <Plus aria-hidden="true" />
              {t("battlefield.newLead")}
            </Link>
          </Button>
        }
      />

      <p className="sr-only" role="status" aria-live="polite">
        {announcement}
      </p>
      {battlefield.isError && battlefield.data !== undefined && (
        <p className="text-warning-text flex items-start gap-2 text-sm" role="status">
          <AlertTriangle className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
          {t("battlefield.reloadError")}
        </p>
      )}
      {relations.length >= BATTLEFIELD_MAX_LEADS && (
        <p className="text-muted-foreground text-sm" role="status">
          {t("battlefield.capped", { max: BATTLEFIELD_MAX_LEADS })}
        </p>
      )}

      {battlefield.isError && battlefield.data === undefined ? (
        <LoadError
          title={t("battlefield.loadError")}
          message={relationErrorText(battlefield.error, t, "errors.loadHint")}
          retryLabel={tErrors("tryAgain")}
          onRetry={() => void battlefield.refetch()}
        />
      ) : battlefield.data === undefined ? (
        <div className={BATTLEFIELD_BOARD_CLASS} aria-busy="true">
          <span className="sr-only">{t("battlefield.loading")}</span>
          {BATTLEFIELD_COLUMNS.map((stage) => (
            <div key={stage} className={cn(BATTLEFIELD_COLUMN_CLASS, "gap-3")}>
              <div className="bg-card h-4 w-24 animate-pulse rounded-md" />
              <div className="bg-card h-24 animate-pulse rounded-lg" />
            </div>
          ))}
        </div>
      ) : relations.length === 0 ? (
        <EmptyState
          title={t("battlefield.emptyTitle")}
          description={t("battlefield.empty")}
          action={
            <Button asChild>
              <Link href={{ pathname: "/relations/new", query: { type: RelationType.LEAD } }}>
                <Plus aria-hidden="true" />
                {t("battlefield.newLead")}
              </Link>
            </Button>
          }
        />
      ) : (
        <div className={BATTLEFIELD_BOARD_CLASS}>
          {BATTLEFIELD_COLUMNS.map((stage) => {
            const columnRelations = relationsByStage.get(stage) ?? [];
            const columnTotal = columnValueTotal(columnRelations);
            const headingId = `battlefield-column-${stage}`;
            const hintId = `battlefield-column-hint-${stage}`;
            const isClosedColumn = stage === PipelineStage.CLOSED;
            return (
              <section
                key={stage}
                aria-labelledby={headingId}
                aria-describedby={isClosedColumn ? hintId : undefined}
                onDragOver={(event) => {
                  if (draggingId === null) return;
                  // The drop is still taken, so a refused one can say why; the
                  // column only does not light up as a place the card can go.
                  event.preventDefault();
                  event.dataTransfer.dropEffect = "move";
                  const accepts =
                    dragged !== null && battlefieldDropRefusal(dragged, stage) === null;
                  const next = accepts ? stage : null;
                  if (dropStage !== next) setDropStage(next);
                }}
                onDragLeave={(event) => {
                  // Leaving for a card inside the column is not leaving the column.
                  if (!event.currentTarget.contains(event.relatedTarget as Node | null)) {
                    setDropStage((current) => (current === stage ? null : current));
                  }
                }}
                onDrop={(event) => {
                  event.preventDefault();
                  handleDrop(stage, event.dataTransfer.getData("text/plain") || draggingId || "");
                }}
                className={cn(
                  BATTLEFIELD_COLUMN_CLASS,
                  dropStage === stage && "border-primary bg-accent"
                )}
              >
                <div className="mb-2 flex shrink-0 flex-col gap-1 px-1 pt-1">
                  <div className="flex items-center justify-between gap-2">
                    <h2 id={headingId} className="truncate text-sm font-semibold">
                      {t(`stages.${stage}`)}
                    </h2>
                    <Badge variant="secondary" className="tabular-nums" aria-hidden="true">
                      {columnRelations.length}
                    </Badge>
                    <span className="sr-only">
                      {t("battlefield.columnCount", { count: columnRelations.length })}
                    </span>
                  </div>
                  {isClosedColumn && (
                    <p id={hintId} className="text-muted-foreground text-xs">
                      {t("battlefield.closedHint")}
                    </p>
                  )}
                  {columnTotal !== null && (
                    <p className="text-muted-foreground text-xs tabular-nums">
                      {t("battlefield.columnTotal", {
                        value: format.number(columnTotal, { style: "currency", currency: "EUR" }),
                      })}
                    </p>
                  )}
                </div>
                {columnRelations.length === 0 ? (
                  <p className="text-muted-foreground py-4 text-center text-xs">
                    {t("battlefield.emptyColumn")}
                  </p>
                ) : (
                  // The negative margin and matching padding keep the cards' focus ring
                  // and hover shadow inside the list's scroll box.
                  <ul className="-m-1 flex flex-col gap-2 p-1 md:min-h-0 md:flex-1 md:overflow-y-auto">
                    {columnRelations.map((relation) => (
                      <RelationBattlefieldCard
                        key={relation.id}
                        relation={relation}
                        isDragging={draggingId === relation.id}
                        onDragStart={setDraggingId}
                        onDragEnd={endDrag}
                        onMove={handleStageSelect}
                      />
                    ))}
                  </ul>
                )}
              </section>
            );
          })}
        </div>
      )}
    </div>
  );
}
