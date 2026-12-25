"use client";

import type { ComponentType } from "react";
import {
  Archive,
  CalendarDays,
  Clock,
  Inbox,
  PenLine,
  Pencil,
  Send,
  ShieldX,
  Trash2,
  Users,
} from "lucide-react";
import { useTranslations } from "next-intl";
import { matchesPath, type SkyLinkProps } from "@oba/ui/sky/app-shell";
import { Button } from "@oba/ui/sky/button";
import {
  SidebarGroup,
  SidebarGroupContent,
  SidebarGroupLabel,
  SidebarMenu,
  SidebarMenuBadge,
  SidebarMenuButton,
  SidebarMenuItem,
  useSidebar,
} from "@oba/ui/sky/sidebar";
import { CALENDAR_PATH, mailViewPath, newMailPath } from "@/lib/routes";
import { useMailCounts, useSharedMailboxes } from "../hooks/use-mails";
import { MailFolderSchema, type MailFolder } from "../schemas";

type Icon = ComponentType<{ className?: string }>;

const FOLDER_ICONS: Record<MailFolder, Icon> = {
  inbox: Inbox,
  later: Clock,
  drafts: Pencil,
  sent: Send,
  archive: Archive,
  blocked: ShieldX,
  trash: Trash2,
};

export type MailMenuProps = {
  /** The current path with the locale stripped, so it compares with the hrefs. */
  pathname: string;
  link: ComponentType<SkyLinkProps>;
};

/**
 * Mail's menu: the button for a new mail, the user's folders, the mailboxes
 * the team shares and the calendar. A folder that holds something to look at
 * carries its number. A click closes the menu sheet of a
 * narrow window, because the sheet covers the page it opens.
 */
export function MailMenu({ pathname, link: Link }: MailMenuProps) {
  const t = useTranslations("menu");
  const { setOpenMobile } = useSidebar();
  // While the counts load or fail the folders show without a number.
  const counts: Partial<Record<string, number>> = useMailCounts().data?.data ?? {};
  const sharedMailboxes = useSharedMailboxes();
  const closeSheet = () => setOpenMobile(false);

  const entry = (href: string, label: string, EntryIcon: Icon, count = 0) => {
    const isActive = matchesPath(pathname, href);
    return (
      <SidebarMenuItem key={href}>
        <SidebarMenuButton
          asChild
          isActive={isActive}
          tooltip={label}
          className="h-[38px] gap-[11px] px-3 [&>svg]:size-[17px]"
        >
          <Link href={href} aria-current={isActive ? "page" : undefined} onClick={closeSheet}>
            <EntryIcon className="shrink-0" />
            <span>{label}</span>
          </Link>
        </SidebarMenuButton>
        {count > 0 && (
          <SidebarMenuBadge className="text-muted-foreground peer-data-[active=true]/menu-button:text-link right-2 text-[13px] font-normal peer-data-[size=default]/menu-button:top-[9px]">
            {count}
          </SidebarMenuBadge>
        )}
      </SidebarMenuItem>
    );
  };

  return (
    <>
      <SidebarGroup className="p-0">
        <Button asChild size="lg" className="h-11 w-full rounded-[14px] font-semibold">
          <Link href={newMailPath(pathname)} aria-label={t("newMail")} onClick={closeSheet}>
            <PenLine aria-hidden />
            <span className="group-data-[collapsible=icon]:hidden">{t("newMail")}</span>
          </Link>
        </Button>
      </SidebarGroup>
      <SidebarGroup className="-mt-2 p-0">
        <SidebarGroupContent>
          <SidebarMenu className="gap-0.5">
            {MailFolderSchema.options.map((folder) =>
              entry(
                mailViewPath(folder),
                t(`folders.${folder}`),
                FOLDER_ICONS[folder],
                counts[folder]
              )
            )}
          </SidebarMenu>
        </SidebarGroupContent>
      </SidebarGroup>
      {sharedMailboxes.length > 0 && (
        <SidebarGroup className="p-0">
          <SidebarGroupLabel className="h-[21px] items-start">{t("shared")}</SidebarGroupLabel>
          <SidebarGroupContent>
            <SidebarMenu className="gap-0.5">
              {sharedMailboxes.map((mailbox) => entry(mailViewPath(mailbox), mailbox, Users))}
            </SidebarMenu>
          </SidebarGroupContent>
        </SidebarGroup>
      )}
      <SidebarGroup className="p-0">
        <SidebarGroupLabel className="h-[21px] items-start">{t("planning")}</SidebarGroupLabel>
        <SidebarGroupContent>
          <SidebarMenu className="gap-0.5">
            {entry(CALENDAR_PATH, t("calendar"), CalendarDays)}
          </SidebarMenu>
        </SidebarGroupContent>
      </SidebarGroup>
    </>
  );
}
