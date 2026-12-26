"use client";

import { Link } from "@oba/shared/libs/i18n/navigation";
import { Avatar, AvatarFallback, AvatarImage } from "@oba/ui/components/avatar";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@oba/ui/components/dropdown-menu";
import { Switch } from "@oba/ui/components/switch";
import { ChevronDown, Loader2, LogOut, Moon, User } from "lucide-react";
import { useSession } from "next-auth/react";
import { useTranslations } from "next-intl";
import {
  useOrganizationSwitch,
  type OrganizationSwitchOptions,
} from "@oba/shared/features/organizations/hooks/use-organization-switch";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import {
  MENU_ACCENT,
  MENU_DIVIDER,
  MENU_MUTED,
  MENU_PANEL,
  MENU_PANEL_PADDING,
  MENU_ROW,
  MENU_ROW_HIGHLIGHT,
} from "@oba/ui/components/menu-panel";
import { cn } from "@oba/ui/lib/utils";
import { submitLogout } from "@oba/shared/libs/auth/logout-client";
import { OrganizationMenuSection } from "./organization-menu-section";

/** The theme an app lets the Dark mode row switch. */
export interface ProfileDropdownDarkMode {
  /** Whether the dark theme is the one in use. */
  isDark: boolean;
  /** Called with the theme the user switched to: true for dark, false for light. */
  onChange: (isDark: boolean) => void;
}

export interface ProfileDropdownProps {
  /**
   * Lists the user's organizations in the menu, to switch between them, and
   * names the current one in the trigger; the options say which organizations
   * the app offers (`{}` for every one). Without it the menu has no
   * organizations.
   */
  organizations?: OrganizationSwitchOptions;
  /**
   * Makes the Dark mode row a working switch between light and dark. The app
   * owns the theme: it says which one is in use and saves the change. Without
   * it the row is the disabled "Soon" row.
   */
  darkMode?: ProfileDropdownDarkMode;
  /** Applied to the trigger. */
  className?: string;
  /**
   * Optional extra menu content rendered between Dark mode and Log out, such
   * as `LanguageSwitcherSubMenu`. Must be
   * dropdown-menu content (an item, a group or a submenu); it is rendered
   * directly inside `DropdownMenuContent`.
   */
  extraMenuContent?: React.ReactNode;
  /**
   * Where Profile leads. The default is the app's own page; an app without one
   * passes the absolute URL of the Account app's profile.
   */
  profileHref?: string;
}

const DEFAULT_PROFILE_HREF = "/profile";

const PANEL = cn(MENU_PANEL, MENU_PANEL_PADDING, "w-[min(18rem,calc(100vw-2rem))] min-w-[220px]");
/** A row of the menu. */
const ROW = cn(MENU_ROW, MENU_ROW_HIGHLIGHT, "cursor-pointer");
/**
 * The Dark mode row while it does not work yet: not highlighted, not
 * pointer-led and not dimmed as a whole, since its own "Soon" and the disabled
 * switch say so.
 */
const DARK_MODE_ROW = cn(MENU_ROW, "cursor-default data-[disabled]:opacity-100");
/** The dark theme's off track is half transparent, which is too faint on the panel. */
const DARK_MODE_SWITCH = "dark:data-[state=unchecked]:bg-input";

/**
 * The user menu: name and email, the organizations the user can switch to,
 * Profile, Dark mode, optional extra content (the language submenu), Log out.
 * The trigger names the current organization below the first name, so the user
 * always sees where they are; on a narrow window it is the avatar alone and
 * its accessible name tells the organization.
 *
 * Dark mode is not available yet in most apps, so its row is disabled by
 * default: the menu skips it when moving by keyboard, it has no action, and
 * its switch stays off. An app with a working theme passes `darkMode`, and
 * the row switches between light and dark; choosing it keeps the menu open,
 * so the switch is seen to flip.
 *
 * It is presentation only and owns no session side effects: the host calls
 * `useAccountSessionSync` (pending-invitation session sync, stored-theme sync)
 * from a place that is mounted on every page and at every viewport width.
 */
export function ProfileDropdown({
  organizations,
  darkMode,
  className,
  extraMenuContent,
  profileHref = DEFAULT_PROFILE_HREF,
}: ProfileDropdownProps = {}) {
  const { data: session } = useSession();
  const { data: user } = useGetMe();
  const t = useTranslations("common");
  const tRoot = useTranslations();
  const organizationSwitch = useOrganizationSwitch(organizations ?? {});

  // Derive display values from useGetMe data, falling back to session data
  const firstName = user?.data?.profile?.firstName ?? session?.user?.name?.split(" ")[0];
  const lastName =
    user?.data?.profile?.lastName ?? session?.user?.name?.split(" ").slice(1).join(" ");
  const email = user?.data?.email ?? session?.user?.email;

  const userInitials =
    user?.data?.profile?.firstName && user?.data?.profile?.lastName
      ? `${user.data.profile.firstName.charAt(0)}${user.data.profile.lastName.charAt(0)}`
      : email
          ?.split("@")[0]
          ?.split("")
          .map((n) => n[0])
          .join("")
          .toUpperCase() || "U";

  const handleLogout = () => {
    // Ends the app and the Keycloak session; the user lands on the app's
    // public home. Re-auth goes through /api/auth/login on demand.
    submitLogout();
  };

  // Don't render if no session at all
  if (!session?.user) {
    return null;
  }

  const organizationName = organizations && organizationSwitch.currentLabel;
  const isSwitchBusy = organizations !== undefined && organizationSwitch.isBusy;
  const iconClassName = cn("size-4", MENU_ACCENT);

  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <button
          aria-label={
            organizationName &&
            tRoot("accountMenu", {
              name: firstName || email || userInitials,
              organization: organizationName,
            })
          }
          title={organizationName}
          aria-busy={isSwitchBusy || undefined}
          className={cn(
            "hover:bg-muted data-[state=open]:bg-muted flex items-center gap-1 rounded-lg px-1 py-0.5 transition-colors duration-150 md:gap-3 md:rounded-xl md:px-3 md:py-1.5",
            className
          )}
        >
          <Avatar className="h-7 w-7 rounded-md md:rounded-lg">
            <AvatarImage src={undefined} alt={userInitials} />
            <AvatarFallback className="bg-korur-blue-light text-korur-blue-strong rounded-md text-sm font-semibold md:rounded-lg">
              {userInitials}
            </AvatarFallback>
          </Avatar>
          <span className="text-foreground hidden min-w-0 text-start text-sm font-medium md:block">
            <span className="block max-w-40 truncate leading-tight">{firstName}</span>
            {organizationName && (
              <span className="text-muted-foreground block max-w-40 truncate text-xs leading-tight font-normal">
                {organizationName}
              </span>
            )}
          </span>
          {isSwitchBusy ? (
            <Loader2 className="hidden h-4 w-4 animate-spin md:block" />
          ) : (
            <ChevronDown className="hidden h-4 w-4 md:block" />
          )}
        </button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" sideOffset={8} className={PANEL}>
        <DropdownMenuLabel className="px-3 py-2">
          <div className="flex flex-col space-y-1">
            <p className="text-[15px] leading-snug font-semibold break-words">
              {firstName} {lastName}
            </p>
            {email && <p className={cn(MENU_MUTED, "text-xs break-all")}>{email}</p>}
          </div>
        </DropdownMenuLabel>
        <DropdownMenuSeparator className={MENU_DIVIDER} />
        {organizations && (
          <>
            <OrganizationMenuSection {...organizationSwitch} />
            <DropdownMenuSeparator className={MENU_DIVIDER} />
          </>
        )}
        <DropdownMenuItem asChild className={ROW}>
          <Link href={profileHref}>
            <User className={iconClassName} />
            <span>{t("profile")}</span>
          </Link>
        </DropdownMenuItem>
        {darkMode ? (
          <DropdownMenuItem
            role="menuitemcheckbox"
            aria-checked={darkMode.isDark}
            onSelect={(event) => {
              event.preventDefault();
              darkMode.onChange(!darkMode.isDark);
            }}
            className={ROW}
          >
            <Moon className={iconClassName} />
            <span>{t("darkMode")}</span>
            {/* The row is the control; the switch only shows its state. */}
            <Switch
              checked={darkMode.isDark}
              tabIndex={-1}
              aria-hidden="true"
              className={cn("pointer-events-none ms-auto", DARK_MODE_SWITCH)}
            />
          </DropdownMenuItem>
        ) : (
          <DropdownMenuItem disabled className={DARK_MODE_ROW}>
            <Moon className={iconClassName} />
            <span>{t("darkMode")}</span>
            <span className={cn(MENU_MUTED, "ms-auto text-xs font-normal")}>{t("soon")}</span>
            <Switch
              checked={false}
              disabled
              tabIndex={-1}
              aria-hidden="true"
              className={DARK_MODE_SWITCH}
            />
          </DropdownMenuItem>
        )}
        {extraMenuContent}
        <DropdownMenuSeparator className={MENU_DIVIDER} />
        <DropdownMenuItem onClick={handleLogout} className={ROW}>
          <LogOut className={iconClassName} />
          <span>{t("logOut")}</span>
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
