import { describe, expect, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import { SkyLabelsProvider } from "./labels";
import { SidebarProvider, SidebarRail, SidebarTrigger } from "./sidebar";

function menuControls(): ReactNode {
  return (
    <SidebarProvider>
      <SidebarTrigger />
      <SidebarRail />
    </SidebarProvider>
  );
}

describe("menu toggle", () => {
  test("is named in the language the app supplies", () => {
    const html = renderToStaticMarkup(
      <SkyLabelsProvider
        labels={{
          close: "Sluiten",
          toggleMenu: "Menu tonen of verbergen",
          menu: "Menu",
          menuDescription: "De pagina's en onderdelen van de app",
          resizeMenu: "Zijbalk vergroten of verkleinen",
          collapse: "Inklappen",
          collapseMenu: "Menu inklappen",
          expandMenu: "Menu uitklappen",
        }}
      >
        {menuControls()}
      </SkyLabelsProvider>
    );
    expect(html).toContain('<span class="sr-only">Menu tonen of verbergen</span>');
    expect(html).toContain('aria-label="Menu tonen of verbergen"');
    expect(html).not.toContain("Toggle Sidebar");
  });

  test("falls back to English in an app that supplies no labels", () => {
    expect(renderToStaticMarkup(menuControls())).toContain('aria-label="Show or hide the menu"');
  });
});
