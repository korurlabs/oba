"use client";

import { LayoutGrid } from "lucide-react";
import { useTranslations } from "next-intl";
import { useId } from "react";
import { Button } from "@oba/ui/components/button";
import { Popover, PopoverContent, PopoverTrigger } from "@oba/ui/components/popover";
import { cn } from "@oba/ui/lib/utils";
import { menuApps, type ObaAppId } from "../../constants/apps";
import { canOpenApp } from "../../features/organizations/lib/app-access";
import { useGetMe } from "../../features/users/hooks/use-get-me";
import { useRuntimeConfig } from "../../providers/RuntimeConfigProvider";

/**
 * The panel of the app menu. It is a place to choose an app, not a list of
 * settings, so it does not take the ops grid look of the header's other
 * panels: a plain surface with rounded tiles lets the marks stand out
 * and shows the current app by its tint alone. It scrolls inside a window that
 * is too short for it, such as a phone's.
 */
const PANEL = cn(
  "max-h-(--radix-popover-content-available-height) w-[min(520px,calc(100vw-40px))] overflow-y-auto",
  "rounded-[10px] border-app-menu-border bg-popover px-3 pt-3.5 pb-3 text-app-menu-foreground shadow-(--app-menu-shadow)"
);
const TILE = "flex min-w-0 flex-col items-start gap-[9px] rounded-lg px-[13px] pt-[13px] pb-3";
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
 * signed in.
 *
 * An app is listed only when it has something to show the user (see
 * `canOpenApp`); the current app is always listed.
 *
 * While the user is unknown (loading, or the load failed) Ulak stays hidden,
 * so that a member never sees a link that leads nowhere. The other apps stay
 * listed in that state, because most users can open them and the API refuses
 * them anyway when no grant exists; hiding them would make them flicker.
 */
export function AppSwitcher({ currentAppId, className }: AppSwitcherProps) {
  const t = useTranslations("apps");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const config = useRuntimeConfig();
  const headingId = useId();
  const apps = menuApps(config).filter((app) => {
    if (app.id === currentAppId) return true;
    if (!me && app.id !== "ulak") return true;
    return canOpenApp(me, app.id);
  });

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
        <h2
          id={headingId}
          className="mb-2 px-3 text-[15px] leading-[22px] font-semibold tracking-normal text-inherit"
        >
          {t("yourApps")}
        </h2>
        <div
          role="group"
          aria-labelledby={headingId}
          className="grid grid-cols-2 gap-1 min-[520px]:grid-cols-3"
        >
          {apps.map((app) => {
            const isCurrent = app.id === currentAppId;
            const Mark = app.mark;
            const tile = (
              <>
                <Mark className="shrink-0" />
                <span className="flex min-w-0 flex-col gap-[3px]">
                  <span className="flex flex-wrap items-center gap-x-[7px] text-sm leading-5 font-semibold">
                    {t(`${app.id}.name`)}
                    {isCurrent && (
                      <span className="text-app-menu-link text-[11px] leading-4 font-medium">
                        {t("current")}
                      </span>
                    )}
                  </span>
                  <span className="text-app-menu-muted text-xs leading-[17px]">
                    {t(`${app.id}.description`)}
                  </span>
                </span>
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
