"use client";

import { Building2, Check, Plus } from "lucide-react";
import { useTranslations } from "next-intl";
import { useEffect, useRef } from "react";
import {
  DropdownMenuItem,
  DropdownMenuRadioGroup,
  DropdownMenuRadioItem,
  DropdownMenuSeparator,
} from "@oba/ui/components/dropdown-menu";
import {
  MENU_ACCENT,
  MENU_DIVIDER,
  MENU_ROW,
  MENU_ROW_CHOSEN,
  MENU_ROW_HIGHLIGHT,
  MENU_ROW_NO_INDICATOR,
} from "@oba/ui/components/menu-panel";
import { cn } from "@oba/ui/lib/utils";
import type { OrganizationSwitch } from "@oba/shared/features/organizations/hooks/use-organization-switch";
import { MenuSubPanel } from "./menu-sub-panel";

/** The current organization is marked by a check mark, a light tint and its weight, so never by colour alone. */
const ORGANIZATION_ROW = cn(
  MENU_ROW,
  MENU_ROW_NO_INDICATOR,
  MENU_ROW_HIGHLIGHT,
  MENU_ROW_CHOSEN,
  "cursor-pointer"
);

/**
 * The organizations inside the profile menu: one row that names the current
 * one and opens the others beside the menu, with the row that creates one below
 * them. A user without any organization has nothing to choose, so for them the
 * menu offers the creation itself.
 */
export function OrganizationMenuSection({
  organizations,
  currentOrganizationId,
  currentName,
  currentLabel,
  isBusy,
  switchTo,
  createOrganization,
}: OrganizationSwitch) {
  const t = useTranslations();

  const createRow = (
    <DropdownMenuItem
      onSelect={createOrganization}
      className={cn(MENU_ROW, MENU_ROW_HIGHLIGHT, "cursor-pointer")}
    >
      <Plus className={cn("size-4", MENU_ACCENT)} aria-hidden />
      <span>{t("createOrganization")}</span>
    </DropdownMenuItem>
  );

  if (organizations.length === 0 && !currentOrganizationId && !isBusy) {
    return createRow;
  }

  return (
    <MenuSubPanel
      icon={Building2}
      label={currentLabel}
      accessibleName={
        currentName ? t("currentOrganization", { organization: currentName }) : undefined
      }
      className="md:w-[min(18rem,calc(100vw-2rem))]"
    >
      {organizations.length > 0 && (
        <>
          <OrganizationList
            organizations={organizations}
            currentOrganizationId={currentOrganizationId}
            isBusy={isBusy}
            switchTo={switchTo}
          />
          <DropdownMenuSeparator className={MENU_DIVIDER} />
        </>
      )}
      {createRow}
    </MenuSubPanel>
  );
}

/**
 * The organizations to choose from. A long list scrolls inside itself, so the
 * row below it stays in reach, and opens at the current organization.
 */
function OrganizationList({
  organizations,
  currentOrganizationId,
  isBusy,
  switchTo,
}: Pick<OrganizationSwitch, "organizations" | "currentOrganizationId" | "isBusy" | "switchTo">) {
  const t = useTranslations();
  const listRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const list = listRef.current;
    const current = list?.querySelector<HTMLElement>('[aria-checked="true"]');
    if (list && current) {
      list.scrollTop = current.offsetTop - (list.clientHeight - current.offsetHeight) / 2;
    }
  }, []);

  return (
    <DropdownMenuRadioGroup
      ref={listRef}
      aria-label={t("yourOrganizations")}
      value={currentOrganizationId ?? ""}
      onValueChange={(organizationId) => void switchTo(organizationId)}
      className="relative flex max-h-[min(17.5rem,40vh)] [scrollbar-width:thin] flex-col gap-0.5 overflow-y-auto overscroll-contain"
    >
      {organizations.map((organization) => (
        <DropdownMenuRadioItem
          key={organization.id}
          value={organization.id}
          disabled={isBusy}
          className={ORGANIZATION_ROW}
        >
          <span className="min-w-0 flex-1">{organization.name}</span>
          {organization.id === currentOrganizationId && (
            <Check className={cn("size-4", MENU_ACCENT)} aria-hidden />
          )}
        </DropdownMenuRadioItem>
      ))}
    </DropdownMenuRadioGroup>
  );
}
