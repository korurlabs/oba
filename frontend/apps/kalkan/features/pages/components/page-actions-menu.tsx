"use client";

import { useTranslations } from "next-intl";
import {
  FilePlus,
  History,
  Languages,
  MoreHorizontal,
  Settings2,
  ShieldCheck,
  Trash2,
} from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuGroup,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@oba/ui/sky/dropdown-menu";
import { newPageHref, pageEditHref, pageHistoryHref, pagePermissionsHref } from "@/lib/routes";
import type { KalkanLocale } from "../schemas";

export type PageActionsMenuProps = {
  pageId: string;
  canEdit: boolean;
  canSeeHistory: boolean;
  /** Access is set on a section's root only, by whoever manages the section. */
  canManageAccess: boolean;
  canDelete: boolean;
  isDeleting: boolean;
  /** The language the page has no text in yet; an editor can start it from here. */
  missingLocale?: KalkanLocale;
  onAddLanguage: (locale: KalkanLocale) => void;
  /** Asks for the delete; the page view confirms it first. */
  onDelete: () => void;
};

/**
 * What a reader does with a page now and then, behind one button beside its
 * title, so the title is not crowded by a row of buttons. Delete stands apart
 * at the end. There is no button when the reader may do none of it.
 */
export function PageActionsMenu({
  pageId,
  canEdit,
  canSeeHistory,
  canManageAccess,
  canDelete,
  isDeleting,
  missingLocale,
  onAddLanguage,
  onDelete,
}: PageActionsMenuProps) {
  const t = useTranslations("pageView");
  const hasLinks = canEdit || canSeeHistory || canManageAccess;
  if (!hasLinks && !canDelete) return null;

  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button variant="outline" size="icon" aria-label={t("moreActions")}>
          <MoreHorizontal aria-hidden="true" />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end">
        {hasLinks && (
          <DropdownMenuGroup>
            {canEdit && (
              <DropdownMenuItem asChild>
                <Link href={newPageHref(pageId)}>
                  <FilePlus aria-hidden="true" />
                  {t("newChild")}
                </Link>
              </DropdownMenuItem>
            )}
            {canEdit && missingLocale && (
              <DropdownMenuItem onSelect={() => onAddLanguage(missingLocale)}>
                <Languages aria-hidden="true" />
                {t("addLanguage", { language: t(`locales.${missingLocale}`) })}
              </DropdownMenuItem>
            )}
            {canSeeHistory && (
              <DropdownMenuItem asChild>
                <Link href={pageHistoryHref(pageId)}>
                  <History aria-hidden="true" />
                  {t("history")}
                </Link>
              </DropdownMenuItem>
            )}
            {canManageAccess && (
              <DropdownMenuItem asChild>
                <Link href={pagePermissionsHref(pageId)}>
                  <ShieldCheck aria-hidden="true" />
                  {t("permissions")}
                </Link>
              </DropdownMenuItem>
            )}
            {canEdit && (
              <DropdownMenuItem asChild>
                <Link href={pageEditHref(pageId)}>
                  <Settings2 aria-hidden="true" />
                  {t("settings")}
                </Link>
              </DropdownMenuItem>
            )}
          </DropdownMenuGroup>
        )}
        {hasLinks && canDelete && <DropdownMenuSeparator />}
        {canDelete && (
          <DropdownMenuGroup>
            <DropdownMenuItem variant="destructive" disabled={isDeleting} onSelect={onDelete}>
              <Trash2 aria-hidden="true" />
              {t("delete")}
            </DropdownMenuItem>
          </DropdownMenuGroup>
        )}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
