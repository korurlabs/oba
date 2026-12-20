"use client";

import {
  Bot,
  ExternalLink,
  GitPullRequest,
  MessageSquare,
  Puzzle,
  ShieldX,
  SquareKanban,
  Upload,
} from "lucide-react";
import { useTranslations } from "next-intl";
import type { ReactNode } from "react";

import { SkillChip, StateBadge } from "@/components/common";
import { Badge } from "@oba/ui/sky/badge";
import { scopeValue } from "@/features/scope/components/scope-data";
import { skillDetailHref } from "@/features/skills/components/skill-links";
import { exactDateTimeText } from "@/lib/format-time";
import { cn } from "@/lib/utils";

import { clockTime, duration } from "./session-data";
import type { CommandKind, TimelineItem } from "./timeline-data";

export type TimelineProps = {
  items: readonly TimelineItem[];
  /** The session's repository, whose skills a skill chip opens; null when it has none. */
  repositoryId?: string | null;
};

/** Where a scope delivers its skills, one folder per skill. */
const SKILLS_DIRECTORY = ".agents/skills";

/**
 * A skill's page in the session's repository, where that skill was loaded
 * from; without a repository, the skill page picks its own scope. The skill
 * page finds a skill by its folder, and a delivered skill lives in
 * `.agents/skills/<name>`, so the session's skill name becomes that folder.
 */
export function sessionSkillHref(name: string, repositoryId: string | null | undefined): string {
  const query = new URLSearchParams();
  if (repositoryId) query.set("scope", scopeValue({ kind: "REPOSITORY", repositoryId }));
  return skillDetailHref(`${SKILLS_DIRECTORY}/${name}`, query);
}

/** The message key of each command's label. */
const COMMAND_KEYS: Readonly<Record<CommandKind, string>> = {
  push: "push",
  "pull-request": "pullRequest",
  kazan: "kazan",
};

const COMMAND_ICON = {
  push: Upload,
  "pull-request": GitPullRequest,
  kazan: SquareKanban,
} as const;

function Row({ at, icon, children }: { at: string; icon: ReactNode; children: ReactNode }) {
  const tTime = useTranslations("time");
  return (
    <div className="flex items-start gap-3 py-2">
      <time
        dateTime={at}
        title={exactDateTimeText(tTime, at)}
        className="text-muted-foreground w-16 shrink-0 pt-0.5 font-mono text-xs"
      >
        {clockTime(at)}
      </time>
      <span className="text-muted-foreground mt-0.5 shrink-0 [&>svg]:size-4" aria-hidden>
        {icon}
      </span>
      <div className="flex min-w-0 flex-1 flex-wrap items-center gap-2 text-sm">{children}</div>
    </div>
  );
}

function Item({ item, repositoryId }: { item: TimelineItem; repositoryId?: string | null }) {
  const t = useTranslations("sessions");
  switch (item.kind) {
    case "prompt":
      return (
        <Row at={item.at} icon={<MessageSquare />}>
          <span className="line-clamp-3 break-words">
            <span className="font-medium">{t("timeline.prompt")} </span>
            {item.prompt.text}
          </span>
        </Row>
      );
    case "skill": {
      const how = t(
        item.use.source === "preloaded"
          ? "timeline.skill.preloaded"
          : item.use.source === "command"
            ? "timeline.skill.command"
            : "timeline.skill.loaded"
      );
      return (
        <Row at={item.at} icon={<Puzzle />}>
          <span className="text-muted-foreground">{how}</span>
          <SkillChip
            name={item.use.name}
            preloaded={item.use.source === "preloaded"}
            inUse={item.use.inUse}
            href={sessionSkillHref(item.use.name, repositoryId)}
          />
        </Row>
      );
    }
    case "command": {
      const Icon = COMMAND_ICON[item.command];
      return (
        <Row at={item.at} icon={<Icon />}>
          <span className="font-medium">{t(`timeline.command.${COMMAND_KEYS[item.command]}`)}</span>
          {item.run.ok === null ? (
            <StateBadge state="running" />
          ) : item.run.ok ? (
            <Badge variant="success">{t("timeline.ok")}</Badge>
          ) : (
            <Badge variant="error">{t("timeline.failed")}</Badge>
          )}
          <code
            className="text-muted-foreground min-w-0 truncate font-mono text-xs"
            title={item.run.command}
          >
            {item.run.command}
          </code>
          {item.run.url && (
            <a
              href={item.run.url}
              target="_blank"
              rel="noopener noreferrer"
              className="text-primary inline-flex items-center gap-1 text-xs underline underline-offset-4"
            >
              {item.run.url}
              <ExternalLink className="size-3" aria-hidden />
            </a>
          )}
        </Row>
      );
    }
    case "refused":
      return (
        <Row at={item.at} icon={<ShieldX />}>
          <span className="font-mono font-medium">{item.call.tool}</span>
          <Badge variant="error">{t("timeline.refused")}</Badge>
          {item.call.reason && (
            <span className="text-muted-foreground min-w-0 break-words">{item.call.reason}</span>
          )}
        </Row>
      );
    case "agent": {
      const { run } = item;
      const took = duration(t, run.startedAt, run.stoppedAt);
      return (
        <>
          <Row at={run.startedAt} icon={<Bot />}>
            <span className="font-mono font-medium">{run.subagentType}</span>
            <span className="text-muted-foreground">{t("timeline.started")}</span>
            {run.description && <span className="min-w-0 truncate">{run.description}</span>}
            {run.active && <StateBadge state="running" />}
          </Row>
          {item.children.length > 0 && (
            <ol
              className="border-border ml-[5.25rem] border-l pl-4"
              aria-label={t("timeline.workOf", { agent: run.subagentType })}
            >
              {item.children.map((child: TimelineItem) => (
                <li key={`${child.kind}-${child.index}`}>
                  <Item item={child} repositoryId={repositoryId} />
                </li>
              ))}
            </ol>
          )}
          {run.stoppedAt !== null && (
            <Row at={run.stoppedAt} icon={<Bot />}>
              <span className="font-mono font-medium">{run.subagentType}</span>
              <span className="text-muted-foreground">
                {took === null
                  ? t("timeline.stopped")
                  : t("timeline.stoppedAfter", { duration: took })}
              </span>
            </Row>
          )}
        </>
      );
    }
  }
}

/**
 * The session in recorded order: prompts, skills, subagents, pushes, pull
 * requests, Kazan calls and refused tool calls. A subagent's own skills and
 * subagents are indented under it, between its start and its stop.
 */
export function Timeline({ items, repositoryId = null }: TimelineProps) {
  const t = useTranslations("sessions.timeline");
  if (items.length === 0) {
    return <p className="text-muted-foreground text-sm">{t("empty")}</p>;
  }
  return (
    <ol aria-label={t("label")} className={cn("divide-border flex flex-col divide-y")}>
      {items.map((item: TimelineItem) => (
        <li key={`${item.kind}-${item.index}`}>
          <Item item={item} repositoryId={repositoryId} />
        </li>
      ))}
    </ol>
  );
}
