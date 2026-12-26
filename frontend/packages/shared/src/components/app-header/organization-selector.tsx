"use client";

import {
  Select,
  SelectContent,
  SelectGroup,
  SelectItem,
  SelectLabel,
  SelectTrigger,
  SelectValue,
} from "@oba/ui/components/select";
import { useTranslations } from "next-intl";
import { Building2, Check, Loader2, Plus } from "lucide-react";
import { useState } from "react";
import {
  useOrganizationSwitch,
  type OrganizationSwitchOptions,
} from "@oba/shared/features/organizations/hooks/use-organization-switch";
import {
  OPS_GRID_ACCENT,
  OPS_GRID_CHOSEN,
  OPS_GRID_HAIRLINE,
  OPS_GRID_HEADING,
  OPS_GRID_HIGHLIGHT,
  OPS_GRID_NO_INDICATOR,
  OPS_GRID_ROW,
  OPS_GRID_SHADOW,
  OPS_GRID_SURFACE,
} from "@oba/ui/components/ops-grid";
import { cn } from "@oba/ui/lib/utils";

/*
 * The look of the Korur website's language picker: a ghost trigger, and a
 * square grid panel whose rows are parted by hairlines. The current row is
 * marked by a check mark, a light tint and a heavier weight, so it never
 * depends on colour alone. Long names wrap in their row and are cut only in
 * the trigger, which carries the full name as its `title`.
 *
 * The trigger may shrink (`min-w-0` on it and on its value) so a long name, or
 * a narrow place, cuts the name short instead of pushing its neighbours out.
 */
const GRID_TRIGGER =
  "h-8 max-h-8 !min-h-8 min-w-0 gap-2 *:data-[slot=select-value]:min-w-0 rounded-lg border-0 bg-transparent px-2.5 text-sm font-medium shadow-none hover:bg-muted data-[state=open]:bg-muted dark:bg-transparent dark:hover:bg-muted [&>svg:last-child]:size-3.5";
const GRID_PANEL = cn(
  OPS_GRID_SURFACE,
  OPS_GRID_SHADOW,
  "w-[min(20rem,calc(100vw-2rem))] min-w-[220px] [&_[data-radix-select-viewport]]:px-2 [&_[data-radix-select-viewport]]:py-1.5"
);
const GRID_ROW = cn(OPS_GRID_ROW, OPS_GRID_NO_INDICATOR, OPS_GRID_HIGHLIGHT);
// The row's text is its last span; it fills the row, so the check mark sits at the end.
const GRID_SELECTABLE_ROW = cn(
  GRID_ROW,
  OPS_GRID_HAIRLINE,
  OPS_GRID_CHOSEN,
  "[&>span:last-child]:flex-1"
);

export interface OrganizationSelectorProps extends OrganizationSwitchOptions {
  /** Applied to the trigger. */
  className?: string;
}

/**
 * The organizations of the user as a select of its own, for a screen that asks
 * for a choice. The top bar offers the same choice inside the profile menu
 * (see `ProfileDropdown`).
 */
export function OrganizationSelector({ className, ...options }: OrganizationSelectorProps = {}) {
  const {
    organizations,
    currentOrganizationId,
    currentLabel,
    isBusy,
    switchTo,
    createOrganization,
  } = useOrganizationSwitch(options);
  // Controlled, because the "Create organization" row is not a SelectItem, so
  // nothing closes the dropdown for it.
  const [open, setOpen] = useState(false);
  const t = useTranslations();

  const handleCreateOrganization = () => {
    setOpen(false);
    createOrganization();
  };

  // Radix shows the placeholder in place of the children while the value is
  // empty, so both carry the same content and the trigger keeps its icon and
  // label with no organization chosen.
  const triggerContent = (
    <span className="flex min-w-0 items-center gap-2">
      {isBusy ? (
        <Loader2 className={cn("size-4 shrink-0 animate-spin", OPS_GRID_ACCENT)} />
      ) : (
        <Building2 className={cn("size-4 shrink-0", OPS_GRID_ACCENT)} />
      )}
      {/* Below `sm` the trigger is the icon alone; its aria-label names it. */}
      <span className="hidden max-w-56 truncate sm:block">{currentLabel}</span>
    </span>
  );

  return (
    // The empty value is what Radix reads as "nothing selected": no row is
    // marked and the trigger asks for a choice.
    <Select
      value={currentOrganizationId ?? ""}
      onValueChange={switchTo}
      disabled={isBusy}
      open={open}
      onOpenChange={setOpen}
    >
      <SelectTrigger
        className={cn(GRID_TRIGGER, className)}
        aria-label={t("selectOrganization")}
        title={currentLabel}
      >
        <SelectValue aria-label={t("selectOrganization")} placeholder={triggerContent}>
          {triggerContent}
        </SelectValue>
      </SelectTrigger>
      <SelectContent className={GRID_PANEL} align="end" sideOffset={8}>
        {organizations.length > 0 && (
          <SelectGroup>
            <SelectLabel className={OPS_GRID_HEADING}>{t("yourOrganizations")}</SelectLabel>
            {organizations.map((org) => (
              <SelectItem key={org.id} value={org.id} className={GRID_SELECTABLE_ROW}>
                <span className="min-w-0 flex-1">{org.name}</span>
                {org.id === currentOrganizationId && (
                  <Check className={cn("size-4", OPS_GRID_ACCENT)} aria-hidden />
                )}
              </SelectItem>
            ))}
          </SelectGroup>
        )}
        <div
          role="option"
          tabIndex={0}
          className={cn(
            "relative flex w-full cursor-pointer items-center outline-none select-none",
            GRID_ROW
          )}
          onMouseDown={(e) => {
            e.preventDefault();
            handleCreateOrganization();
          }}
          onKeyDown={(e) => {
            if (e.key === "Enter" || e.key === " ") {
              e.preventDefault();
              handleCreateOrganization();
            }
          }}
        >
          <Plus className={cn("size-4", OPS_GRID_ACCENT)} />
          {t("createOrganization")}
        </div>
      </SelectContent>
    </Select>
  );
}
