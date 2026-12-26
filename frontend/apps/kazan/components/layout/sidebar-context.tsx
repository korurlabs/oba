"use client";

import { useSidebar } from "@oba/ui/sky/sidebar";

/**
 * Adapter hook that wraps the sky sidebar's useSidebar() into the shape the
 * Kazan menu rows and the board tree expect:
 *   mobileOpen, openMobile(), closeMobile(), setMobileOpen()
 */
export function useSidebarContext() {
  const ctx = useSidebar();

  return {
    mobileOpen: ctx.openMobile,
    openMobile: () => ctx.setOpenMobile(true),
    closeMobile: () => ctx.setOpenMobile(false),
    setMobileOpen: ctx.setOpenMobile,
    /** Whether the menu shows as icons, so a row can adapt to it; the sheet of a narrow window always shows it whole. */
    state: ctx.isMobile ? "expanded" : ctx.state,
    expandMenu: () => ctx.setOpen(true),
    isMobile: ctx.isMobile,
  };
}
