"use client";

import { useFormatter, useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { daysSinceUpdate, type BattlefieldSignal } from "../lib/battlefield-overview";
import type { RelationListItem } from "../schemas";
import { RelationStageBadge } from "./relation-stage-badge";

/** The rows a list shows; the rest are one click away in the drawer, so the page never grows. */
export const ACTION_LIST_ROWS = 5;

interface BattlefieldActionListProps {
  signal: BattlefieldSignal;
  /** Every relation with the signal, in the order they should be worked. */
  relations: readonly RelationListItem[];
  /** The time a lead's age is measured against. */
  now: Date;
  onOpenAll: (signal: BattlefieldSignal) => void;
}

/**
 * One "act now" list: the first leads a signal points at, each with its
 * stage, value and either its owner or, where the owner says nothing (a
 * quiet or unowned lead), how long nobody touched it. The header counts
 * every lead with the signal and opens them all in the drawer.
 */
export function BattlefieldActionList({
  signal,
  relations,
  now,
  onOpenAll,
}: BattlefieldActionListProps) {
  const t = useTranslations("relations");
  const format = useFormatter();
  const title = t(`battlefield.act.${signal}`);
  const headingId = `battlefield-act-${signal}`;

  const detail = (relation: RelationListItem): string => {
    if (signal === "hot") return relation.owner?.name ?? t("noOwner");
    const days = daysSinceUpdate(relation, now);
    return days === null ? "" : t("battlefield.act.age", { days });
  };

  return (
    <section
      aria-labelledby={headingId}
      className="bg-card flex h-68 min-w-0 flex-col rounded-xl border px-3 py-2 shadow-xs"
    >
      <div className="flex h-8 shrink-0 items-center justify-between gap-2">
        <h2 id={headingId} className="truncate text-sm font-medium">
          {title} <span className="text-muted-foreground tabular-nums">({relations.length})</span>
        </h2>
        {relations.length > 0 && (
          <Button
            variant="ghost"
            size="sm"
            aria-haspopup="dialog"
            className="h-7 px-2 text-xs"
            onClick={() => onOpenAll(signal)}
          >
            {t("battlefield.act.all", { count: relations.length })}
          </Button>
        )}
      </div>
      {relations.length === 0 ? (
        <p className="text-muted-foreground flex flex-1 items-center justify-center text-sm">
          {t("battlefield.act.none")}
        </p>
      ) : (
        <ul className="flex flex-col">
          {relations.slice(0, ACTION_LIST_ROWS).map((relation) => (
            <li
              key={relation.id}
              className="flex h-11 flex-col justify-center gap-0.5 border-t first:border-t-0"
            >
              <span className="flex min-w-0 items-center gap-2">
                <Link
                  href={`/relations/${relation.id}`}
                  title={relation.name}
                  className="text-foreground focus-visible:ring-ring min-w-0 flex-1 truncate rounded-sm text-sm leading-5 font-medium hover:underline focus-visible:ring-2 focus-visible:outline-none"
                >
                  {relation.name}
                </Link>
                <span className="shrink-0 text-xs tabular-nums">
                  {relation.expectedValue === null
                    ? t("battlefield.noValue")
                    : format.number(relation.expectedValue, {
                        style: "currency",
                        currency: "EUR",
                        maximumFractionDigits: 0,
                      })}
                </span>
              </span>
              <span className="text-muted-foreground flex min-w-0 items-center gap-2 text-xs">
                {relation.stage !== null && <RelationStageBadge stage={relation.stage} />}
                <span className="truncate">{detail(relation)}</span>
              </span>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
