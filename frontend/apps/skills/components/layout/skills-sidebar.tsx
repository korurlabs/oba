"use client";

import type { useTranslations } from "next-intl";
import type { ComponentType, MouseEvent } from "react";
import {
  BookOpen,
  Bot,
  Boxes,
  CalendarClock,
  ClipboardList,
  Cpu,
  CreditCard,
  FolderGit2,
  FolderTree,
  GitPullRequest,
  Lightbulb,
  MessagesSquare,
  ScrollText,
  ShieldCheck,
  Sparkles,
  Webhook,
} from "lucide-react";

import { matchesPath, type SkyNavItem, type SkyNavSection } from "@oba/ui/sky/app-shell";

import { mayLeavePage, type DiscardTranslator } from "@/features/versions/components/draft-context";

/** The menu sections: what the agents did, what steers them, and what they may not do. */
type NavSection = "activity" | "configuration" | "guardrails";

/** The translator of the `shell` messages, the words of the menu. */
export type ShellTranslator = ReturnType<typeof useTranslations<"shell">>;

type NavItem = {
  /** The name of its words in the `shell.nav` messages. */
  label: string;
  href: string;
  icon: ComponentType<{ className?: string }>;
  section?: NavSection;
  /** Further path prefixes this entry owns, such as the session pages opened from the wall. */
  alsoActiveOn?: readonly string[];
};

/** The pages in the menu, section by section; a page joins it once it reads Skills' API. */
const NAV_ITEMS: readonly NavItem[] = [
  { label: "machines", href: "/machines", icon: Cpu, section: "activity" },
  {
    label: "sessions",
    href: "/",
    icon: MessagesSquare,
    section: "activity",
    alsoActiveOn: ["/sessions"],
  },
  { label: "plans", href: "/plans", icon: ClipboardList, section: "activity" },
  { label: "runs", href: "/runs", icon: Bot, section: "activity" },
  { label: "duties", href: "/duties", icon: CalendarClock, section: "activity" },
  { label: "lessons", href: "/lessons", icon: Lightbulb, section: "activity" },
  { label: "accounts", href: "/accounts", icon: CreditCard, section: "activity" },
  { label: "repositories", href: "/repositories", icon: FolderGit2, section: "activity" },
  { label: "packs", href: "/packs", icon: Boxes, section: "configuration" },
  { label: "skills", href: "/skills", icon: Sparkles, section: "configuration" },
  { label: "rules", href: "/rules", icon: ScrollText, section: "configuration" },
  { label: "conventions", href: "/conventions", icon: BookOpen, section: "configuration" },
  { label: "pathMapping", href: "/path-mapping", icon: FolderTree, section: "configuration" },
  {
    label: "permissions",
    href: "/guardrails/permissions",
    icon: ShieldCheck,
    section: "guardrails",
  },
  { label: "hooks", href: "/guardrails/hooks", icon: Webhook, section: "guardrails" },
];

const NAV_SECTIONS: readonly NavSection[] = ["activity", "configuration", "guardrails"];

/**
 * Changes sit apart below the sections: a change is how every edit of a pack
 * reaches review, whichever page it was made on.
 */
const CHANGES_ITEM: NavItem = {
  label: "changes",
  href: "/changes",
  icon: GitPullRequest,
};

/**
 * A menu link leaves the page and its open editor, so it asks first while a
 * config edit is unsaved. The menu sits outside the page, so it reads the
 * page's unsaved edits instead of its editor context.
 */
export function guardNavigation(
  t: DiscardTranslator,
  event: Pick<MouseEvent<HTMLAnchorElement>, "preventDefault">,
  confirm: (question: string) => boolean = (question: string) => window.confirm(question)
): void {
  if (!mayLeavePage(t, confirm)) event.preventDefault();
}

/** A menu entry as the shell takes it: active on its own page and on every prefix it also owns. */
function toSkyItem(t: ShellTranslator, item: NavItem): SkyNavItem {
  const prefixes: readonly string[] = [item.href, ...(item.alsoActiveOn ?? [])];
  return {
    label: t(`nav.${item.label}`),
    href: item.href,
    icon: item.icon,
    isActive: (pathname: string) =>
      prefixes.some((prefix: string) => matchesPath(pathname, prefix)),
  };
}

/** The menu of the shell, section by section. */
export function skillsNavSections(t: ShellTranslator): SkyNavSection[] {
  return NAV_SECTIONS.map((section: NavSection) => ({
    label: t(`sections.${section}`),
    items: NAV_ITEMS.filter((item: NavItem) => item.section === section).map((item: NavItem) =>
      toSkyItem(t, item)
    ),
  }));
}

/** Changes, set apart at the foot of the menu. */
export function skillsChangesItem(t: ShellTranslator): SkyNavItem {
  return toSkyItem(t, CHANGES_ITEM);
}
