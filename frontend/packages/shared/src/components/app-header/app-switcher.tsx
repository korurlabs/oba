"use client";

import { LayoutGrid } from "lucide-react";
import { useTranslations } from "next-intl";
import { useId } from "react";
import { Button } from "@oba/ui/components/button";
import { MENU_HEADING, MENU_PANEL } from "@oba/ui/components/menu-panel";
import { Popover, PopoverContent, PopoverTrigger } from "@oba/ui/components/popover";
import { cn } from "@oba/ui/lib/utils";
import type { ObaAppId } from "../../constants/apps";
import { useMenuApps } from "../../hooks/use-menu-apps";

/**
 * The panel of the app menu: the surface of the header's other panels, with
 * small tiles that let the marks stand out and show the current app by its
 * tint alone. Its corners are a little rounder, as the panel is larger. It
 * scrolls inside a window that is too short for it, such as a phone's.
 */
const PANEL = cn(
  "max-h-(--radix-popover-content-available-height) w-[min(344px,calc(100vw-40px))] overflow-y-auto",
  MENU_PANEL,
  "rounded-[10px] px-2.5 pt-3 pb-2.5"
);
/** A tile is the mark above the name: the mark alone tells the apps apart. */
const TILE =
  "flex min-w-0 flex-col items-center gap-1.5 rounded-lg px-1 pt-2.5 pb-2 text-center text-xs leading-4 font-semibold";
/** A tile that opens an app: a lighter tint under the pointer and an outline on keyboard focus. */
const TILE_LINK = cn(
  "transition-[background-color] duration-150 motion-reduce:transition-none",
  "hover:bg-app-menu-hover",
  "focus-visible:ring-0 focus-visible:ring-offset-0",
  "focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-solid focus-visible:outline-app-mark"
);

export interface AppSwitcherProps {
  /**
   * The app rendering the switcher; its tile is marked as current and not
   * linked. Account has no tile, so inside Account no tile is current.
   */
  currentAppId: ObaAppId;
  /** Applied to the trigger. */
  className?: string;
}

/**
 * The app menu: the user's apps in a grid behind an icon button. Every other
 * app opens in the same tab: the Oba apps share one sign-in, so the user lands
 * signed in. `useMenuApps` decides which apps are listed.
 */
export function AppSwitcher({ currentAppId, className }: AppSwitcherProps) {
  const t = useTranslations("apps");
  const headingId = useId();
  const apps = useMenuApps(currentAppId);

  return (
    <Popover>
      <PopoverTrigger asChild>
        <Button
          variant="ghost"
          size="icon"
          className={cn(
            "h-8 w-8 cursor-pointer rounded-lg",
            "data-[state=open]:bg-app-menu-current data-[state=open]:text-app-menu-link",
            className
          )}
          aria-label={t("switchApp")}
          title={t("switchApp")}
        >
          <LayoutGrid className="h-4 w-4" />
        </Button>
      </PopoverTrigger>
      <PopoverContent
        align="end"
        sideOffset={20}
        collisionPadding={20}
        aria-labelledby={headingId}
        className={PANEL}
      >
        <h2 id={headingId} className={cn(MENU_HEADING, "mb-1.5 px-1")}>
          {t("yourApps")}
        </h2>
        <div
          role="group"
          aria-labelledby={headingId}
          className="grid grid-cols-3 gap-0.5 min-[360px]:grid-cols-4"
        >
          {apps.map((app) => {
            const isCurrent = app.id === currentAppId;
            const Mark = app.mark;
            const tile = (
              <>
                <Mark className="size-7 shrink-0" />
                <span className="w-full break-words">{t(`${app.id}.name`)}</span>
                {isCurrent && <span className="sr-only">{t("current")}</span>}
              </>
            );

            return isCurrent ? (
              <div key={app.id} aria-current="page" className={cn(TILE, "bg-app-menu-current")}>
                {tile}
              </div>
            ) : (
              <a key={app.id} href={app.url} className={cn(TILE, TILE_LINK)}>
                {tile}
              </a>
            );
          })}
        </div>
      </PopoverContent>
    </Popover>
  );
}
