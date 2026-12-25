"use client";

import { Check, Plus } from "lucide-react";
import { useTranslations } from "next-intl";
import { useEffect, useId, useRef } from "react";
import {
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuRadioGroup,
  DropdownMenuRadioItem,
} from "@oba/ui/components/dropdown-menu";
import {
  OPS_GRID_ACCENT,
  OPS_GRID_HAIRLINE,
  OPS_GRID_HEADING,
  OPS_GRID_HIGHLIGHT,
  OPS_GRID_NO_INDICATOR,
  OPS_GRID_ROW,
} from "@oba/ui/components/ops-grid";
import { cn } from "@oba/ui/lib/utils";
import type { OrganizationSwitch } from "@oba/shared/features/organizations/hooks/use-organization-switch";

/** The current organization is marked by a check mark, a light tint and its weight, so never by colour alone. */
const ORGANIZATION_ROW = cn(
  OPS_GRID_ROW,
  OPS_GRID_NO_INDICATOR,
  OPS_GRID_HIGHLIGHT,
  OPS_GRID_HAIRLINE,
  "cursor-pointer last:border-b-0 data-[state=checked]:bg-[rgb(26_100_184/0.10)] data-[state=checked]:font-semibold"
);

/**
 * The organizations inside the profile menu, and the row that creates one. It
 * renders no menu of its own: it must be a child of a `DropdownMenuContent`.
 *
 * A long list scrolls inside itself, so the rows below it stay in reach, and
 * opens at the current organization.
 */
export function OrganizationMenuSection({
  organizations,
  currentOrganizationId,
  isBusy,
  switchTo,
  createOrganization,
}: OrganizationSwitch) {
  const t = useTranslations();
  const headingId = useId();
  const listRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const list = listRef.current;
    const current = list?.querySelector<HTMLElement>('[aria-checked="true"]');
    if (list && current) {
      list.scrollTop = current.offsetTop - (list.clientHeight - current.offsetHeight) / 2;
    }
  }, []);

  return (
    <>
      {organizations.length > 0 && (
        <>
          <DropdownMenuLabel id={headingId} className={OPS_GRID_HEADING}>
            {t("yourOrganizations")}
          </DropdownMenuLabel>
          <DropdownMenuRadioGroup
            ref={listRef}
            aria-labelledby={headingId}
            value={currentOrganizationId ?? ""}
            onValueChange={(organizationId) => void switchTo(organizationId)}
            className={cn(
              "relative max-h-[min(17.5rem,40vh)] [scrollbar-width:thin] overflow-y-auto overscroll-contain",
              OPS_GRID_HAIRLINE
            )}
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
                  <Check className={cn("size-4", OPS_GRID_ACCENT)} aria-hidden />
                )}
              </DropdownMenuRadioItem>
            ))}
          </DropdownMenuRadioGroup>
        </>
      )}
      <DropdownMenuItem
        onSelect={createOrganization}
        className={cn(OPS_GRID_ROW, OPS_GRID_HIGHLIGHT, "cursor-pointer")}
      >
        <Plus className={cn("size-4", OPS_GRID_ACCENT)} aria-hidden />
        <span>{t("createOrganization")}</span>
      </DropdownMenuItem>
    </>
  );
}
