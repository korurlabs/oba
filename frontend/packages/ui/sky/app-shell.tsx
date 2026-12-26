"use client";

import NextLink from "next/link";
import { usePathname } from "next/navigation";
import { PanelLeftClose, PanelLeftOpen } from "lucide-react";
import {
  useEffect,
  type ComponentPropsWithRef,
  type ComponentType,
  type MouseEvent,
  type ReactNode,
} from "react";

import { cn } from "../src/lib/utils";
import { useSkyLabels } from "./labels";
import {
  FLOATING_WIDTH_DEFAULT_PX,
  FLOATING_WIDTH_MIN_PX,
  renewMenuStateCookie,
  type SkyMenuState,
  type SkyMenuVariant,
} from "./menu-state";
import { ScrollArea } from "./scroll-area";
import {
  Sidebar,
  SidebarContent,
  SidebarFooter,
  SidebarGroup,
  SidebarGroupContent,
  SidebarGroupLabel,
  SidebarMenu,
  SidebarMenuButton,
  SidebarMenuItem,
  SidebarProvider,
  SidebarRail,
  SidebarTrigger,
  useSidebar,
} from "./sidebar";
import { SidebarResizeHandle, SidebarWidthProvider, useSidebarWidthContext } from "./sidebar-width";

/** One link of the menu. */
export type SkyNavItem = {
  label: string;
  href: string;
  icon: ComponentType<{ className?: string }>;
  /**
   * Whether the page at `pathname` belongs to this link. Without it the link
   * is active on its own href and every path below it.
   */
  isActive?: (pathname: string) => boolean;
};

/** A labelled group of links. */
export type SkyNavSection = {
  label: string;
  items: readonly SkyNavItem[];
};

/**
 * The props a link component receives. `next/link` fits; an app with locale
 * routes passes its locale-aware link instead. The menu renders the link
 * through a Radix slot, so the component must forward its ref and props to
 * the anchor.
 */
export type SkyLinkProps = Omit<ComponentPropsWithRef<"a">, "href"> & { href: string };

/** Handles a click on a menu link; calling `preventDefault` keeps the page. */
export type SkyNavClickHandler = (event: MouseEvent<HTMLAnchorElement>) => void;

/**
 * Whether `pathname` is `prefix` or lies below it. The root matches only
 * itself, or every page would light up the link to the start page.
 */
export function matchesPath(pathname: string, prefix: string): boolean {
  if (prefix === "/") return pathname === "/";
  return pathname === prefix || pathname.startsWith(`${prefix}/`);
}

/** Whether the menu marks `item` as the page in view. */
export function isNavItemActive(pathname: string, item: SkyNavItem): boolean {
  return item.isActive ? item.isActive(pathname) : matchesPath(pathname, item.href);
}

/**
 * Runs the app's handler for a click on a menu link, then closes the menu
 * sheet of a narrow window unless the handler kept the page: the sheet covers
 * the page it opens, so it must not stay over it.
 */
export function handleNavClick(
  event: MouseEvent<HTMLAnchorElement>,
  onNavClick: SkyNavClickHandler | undefined,
  closeMobile: () => void
): void {
  onNavClick?.(event);
  if (!event.defaultPrevented) closeMobile();
}

export type SkyNavEntryProps = {
  item: SkyNavItem;
  pathname: string;
  link: ComponentType<SkyLinkProps>;
  onNavClick?: SkyNavClickHandler;
};

/**
 * One menu link. Its size and look (the fill and marks of the page in view)
 * live in `styles.css` with the rest of the menu panel. An app that draws
 * its own menu content uses it for its plain links, so they match the
 * sections' links. A click closes the menu sheet on a narrow window.
 */
export function SkyNavEntry({ item, pathname, link: Link, onNavClick }: SkyNavEntryProps) {
  const { setOpenMobile } = useSidebar();
  return (
    <SidebarMenuItem>
      <SidebarMenuButton asChild isActive={isNavItemActive(pathname, item)} tooltip={item.label}>
        <Link
          href={item.href}
          onClick={(event: MouseEvent<HTMLAnchorElement>) =>
            handleNavClick(event, onNavClick, () => setOpenMobile(false))
          }
        >
          <item.icon />
          <span>{item.label}</span>
        </Link>
      </SidebarMenuButton>
    </SidebarMenuItem>
  );
}

export type SkyMenuSectionsProps = {
  sections: readonly SkyNavSection[];
  pathname: string;
  link: ComponentType<SkyLinkProps>;
  onNavClick?: SkyNavClickHandler;
};

/** The labelled groups of links, each a menu of `SkyNavEntry` links. */
export function SkyMenuSections({ sections, pathname, link, onNavClick }: SkyMenuSectionsProps) {
  return sections.map((section: SkyNavSection) => (
    <SidebarGroup key={section.label}>
      <SidebarGroupLabel>{section.label}</SidebarGroupLabel>
      <SidebarGroupContent>
        <SidebarMenu>
          {section.items.map((item: SkyNavItem) => (
            <SkyNavEntry
              key={item.href}
              item={item}
              pathname={pathname}
              link={link}
              onNavClick={onNavClick}
            />
          ))}
        </SidebarMenu>
      </SidebarGroupContent>
    </SidebarGroup>
  ));
}

export type SkySidebarProps = {
  /**
   * `sidebar`, the default, attaches the menu to the window's edge. `floating`
   * is for an app that draws a quiet menu of its own on the page ground: the
   * panel is as tall as its links and always shows its texts, so it has no
   * button to collapse it.
   */
  variant?: SkyMenuVariant;
  /** The app's pages in labelled groups; an app that draws its whole menu passes none. */
  sections?: readonly SkyNavSection[];
  /** Menu content the app draws itself, such as a page tree, placed after the sections. */
  children?: ReactNode;
  /** Links set apart at the foot of the menu, below a line, such as Settings. */
  footerItems?: readonly SkyNavItem[];
  /** The current path; defaults to the router's. */
  pathname?: string;
  linkComponent?: ComponentType<SkyLinkProps>;
  onNavClick?: SkyNavClickHandler;
  /**
   * Drawn at the panel's right edge in place of the rail that toggles the
   * menu, such as a handle that resizes it.
   */
  edge?: ReactNode;
};

/**
 * The button at the menu's foot that shrinks the menu to icons and widens it
 * again. A narrow window shows the menu as a sheet, which has nothing to shrink.
 */
function CollapseEntry() {
  const { isMobile, open, toggleSidebar } = useSidebar();
  const { collapse, collapseMenu, expandMenu } = useSkyLabels();
  if (isMobile) return null;
  const name = open ? collapseMenu : expandMenu;
  const Icon = open ? PanelLeftClose : PanelLeftOpen;
  return (
    <SidebarMenuItem>
      <SidebarMenuButton
        type="button"
        aria-label={name}
        tooltip={name}
        onClick={toggleSidebar}
        className="sky-menu-collapse"
      >
        <Icon />
        <span>{collapse}</span>
      </SidebarMenuButton>
    </SidebarMenuItem>
  );
}

/**
 * The left menu: the app's pages in sections and any menu content of its
 * own, then the footer links and the button that collapses the menu to icons.
 * It is attached to the left edge of the window, from the top bar to the
 * bottom, with one line between it and the page. The links scroll when they
 * do not fit, and the foot stays in view. The `floating` variant is a panel
 * beside the page instead. The look of both is set in `styles.css`.
 */
export function SkySidebar({
  variant = "sidebar",
  sections = [],
  children,
  footerItems = [],
  pathname,
  linkComponent = NextLink,
  onNavClick,
  edge,
}: SkySidebarProps) {
  const routerPathname = usePathname();
  const current = pathname ?? routerPathname;
  const { isMobile } = useSidebar();
  const collapses = variant === "sidebar";
  const hasFooter = footerItems.length > 0 || (collapses && !isMobile);

  useEffect(() => {
    if (collapses) renewMenuStateCookie();
  }, [collapses]);

  const content = (
    <>
      <SkyMenuSections
        sections={sections}
        pathname={current}
        link={linkComponent}
        onNavClick={onNavClick}
      />
      {children}
    </>
  );
  return (
    <Sidebar
      variant={variant}
      collapsible="icon"
      // The panel spans from the top bar to the window's foot.
      style={{ top: "3.5rem", bottom: 0, height: "auto" }}
    >
      {collapses ? (
        <ScrollArea
          data-slot="sidebar-content"
          data-sidebar="content"
          className="sky-menu-scroll min-h-0 flex-1"
        >
          {content}
        </ScrollArea>
      ) : (
        <SidebarContent className="gap-4 pt-4 pb-2">{content}</SidebarContent>
      )}
      {hasFooter && (
        <SidebarFooter>
          <SidebarMenu>
            {footerItems.map((item: SkyNavItem) => (
              <SkyNavEntry
                key={item.href}
                item={item}
                pathname={current}
                link={linkComponent}
                onNavClick={onNavClick}
              />
            ))}
            {collapses && <CollapseEntry />}
          </SidebarMenu>
        </SidebarFooter>
      )}
      {edge ?? <SidebarRail />}
    </Sidebar>
  );
}

export type SkyTopBarProps = {
  /** The app's wordmark, linked to its start page. */
  logo: ReactNode;
  /** Names the start-page link for assistive technology, such as "Kaya home". */
  homeLabel: string;
  homeHref?: string;
  /** What sits at the right end of the bar, such as the account menu. */
  actions?: ReactNode;
  linkComponent?: ComponentType<SkyLinkProps>;
};

/**
 * The bar across the top: the wordmark and the app's actions. The menu toggle
 * shows only on narrow windows, where the menu is a sheet that has no other
 * way to open; on wider windows the menu stands beside the page.
 *
 * The toggle hides at 768px, the `MOBILE_BREAKPOINT` of `./use-mobile` where the
 * menu stops being a sheet, and not at `md:`: apps may set their own `md`
 * (Kazan's is 744px), which would leave a band of widths where the sheet has
 * no toggle. Change both together.
 */
export function SkyTopBar({
  logo,
  homeLabel,
  homeHref = "/",
  actions,
  linkComponent: Link = NextLink,
}: SkyTopBarProps) {
  return (
    <header className="bg-background/80 sticky top-0 z-40 flex h-14 shrink-0 items-center gap-2 border-b px-3 backdrop-blur">
      <SidebarTrigger className="min-[768px]:hidden" />
      <Link href={homeHref} aria-label={homeLabel} className="flex shrink-0 items-center">
        {logo}
      </Link>
      {actions !== undefined && (
        <div className="ml-auto flex min-w-0 items-center gap-2">{actions}</div>
      )}
    </header>
  );
}

export type SkyAppShellProps = Omit<SkyTopBarProps, "linkComponent"> &
  Omit<SkySidebarProps, "linkComponent" | "children"> & {
    /** The page. */
    children: ReactNode;
    /** Menu content the app draws itself, placed after `sections`. */
    menu?: ReactNode;
    /** Rendered after the frame, inside the sidebar's provider, such as a fixed overlay. */
    overlay?: ReactNode;
    /** The link used by the top bar and the menu; defaults to `next/link`. */
    linkComponent?: ComponentType<SkyLinkProps>;
    /**
     * The page fills the space beside the menu, as a flex column that does not
     * scroll, for a page that lays out and scrolls its own panes, such as a
     * board. Without it the page scrolls in a centred column of at most 80rem.
     */
    fill?: boolean;
    /**
     * Where this browser remembers the menu width the viewer drags to, such as
     * `"kazan-sidebar-width"`. Each app has its own key, so the menu keeps its
     * width per app.
     */
    menuWidthKey: string;
    /** Menu width in px until the viewer drags it; the shared default when left out. */
    menuDefaultWidth?: number;
    /**
     * The menu as the viewer left it, read on the server with `readSkyMenuState`,
     * so the page does not jump when it loads. Without it the menu starts
     * expanded at the default width.
     */
    menuState?: SkyMenuState;
  };

/**
 * Page frame: the top bar across the window, the menu on the left
 * below it, and the page scrolling on its own beside the menu, in a centred
 * column of at most 80rem unless `fill` is set. It is a client component, so an app passes its
 * menu from a client module: the icons are components and cannot cross from
 * the server.
 *
 * The viewer resizes the menu by dragging its right edge (the resize handle
 * takes the place of the rail unless the app passes its own `edge`), and the
 * width is remembered in this browser under `menuWidthKey`.
 */
export function SkyAppShell({
  menuWidthKey,
  menuDefaultWidth,
  menuState,
  ...props
}: SkyAppShellProps) {
  const isFloating = props.variant === "floating";
  return (
    <SidebarWidthProvider
      storageKey={menuWidthKey}
      defaultWidth={menuDefaultWidth ?? (isFloating ? FLOATING_WIDTH_DEFAULT_PX : undefined)}
      minWidth={isFloating ? FLOATING_WIDTH_MIN_PX : undefined}
      initialWidth={menuState?.width}
    >
      <SkyFrame {...props} defaultOpen={menuState?.open} />
    </SidebarWidthProvider>
  );
}

/** The frame inside the width provider, since its sidebar provider reads the width. */
function SkyFrame({
  children,
  overlay,
  logo,
  homeLabel,
  homeHref,
  actions,
  variant = "sidebar",
  sections,
  menu,
  footerItems,
  pathname,
  linkComponent,
  onNavClick,
  edge,
  fill = false,
  defaultOpen,
}: Omit<SkyAppShellProps, "menuWidthKey" | "menuDefaultWidth" | "menuState"> & {
  defaultOpen?: boolean;
}) {
  const { providerStyle, providerClassName } = useSidebarWidthContext();
  return (
    <SidebarProvider defaultOpen={defaultOpen} style={providerStyle} className={providerClassName}>
      <div
        data-slot={variant === "sidebar" ? "app-shell" : undefined}
        className={cn(
          "flex h-svh w-full flex-col overflow-hidden",
          variant === "sidebar" && "bg-background"
        )}
      >
        <SkyTopBar
          logo={logo}
          homeLabel={homeLabel}
          homeHref={homeHref}
          actions={actions}
          linkComponent={linkComponent}
        />
        <div className="flex min-h-0 flex-1">
          <SkySidebar
            variant={variant}
            sections={sections}
            footerItems={footerItems}
            pathname={pathname}
            linkComponent={linkComponent}
            onNavClick={onNavClick}
            edge={edge ?? <SidebarResizeHandle />}
          >
            {menu}
          </SkySidebar>
          {fill ? (
            <main className="flex min-w-0 flex-1 flex-col overflow-hidden">{children}</main>
          ) : (
            <main className="min-w-0 flex-1 overflow-auto">
              <div className="mx-auto w-full max-w-7xl px-4 py-6 sm:px-8 lg:py-10">{children}</div>
            </main>
          )}
        </div>
      </div>
      {overlay}
    </SidebarProvider>
  );
}
