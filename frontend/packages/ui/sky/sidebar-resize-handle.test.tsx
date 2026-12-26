import { afterEach, describe, expect, test } from "bun:test";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";

import { SkyLabelsProvider } from "./labels";
import { SidebarResizeHandle } from "./sidebar-width";
import { Probe, STORAGE_KEY, storage, tree } from "./sidebar-width-support";

const probe = (screen: Screen) => screen.byAttribute("data-probe", "")[0]!;

afterEach(async () => {
  storage.unavailable = false;
  await cleanup();
});

describe("SidebarResizeHandle", () => {
  async function handle(stored: string | null = null) {
    storage.store = new Map(stored === null ? [] : [[STORAGE_KEY, stored]]);
    const screen = await renderLive(
      tree(
        <>
          <SidebarResizeHandle />
          <Probe />
        </>
      )
    );
    await screen.settle();
    const separator = () => screen.byAttribute("role", "separator")[0]!;
    return { screen, separator };
  }

  test("is a labelled vertical separator that reports the width", async () => {
    const { separator } = await handle("272");
    expect(separator().attribute("aria-label")).toBe("Resize the menu");
    expect(separator().attribute("aria-orientation")).toBe("vertical");
    expect(separator().attribute("aria-valuenow")).toBe("272");
    expect(separator().attribute("tabIndex")).toBe("0");
  });

  test("ArrowLeft narrows by 16 and remembers it", async () => {
    const { screen, separator } = await handle();
    await separator().keyDown("ArrowLeft");
    expect(probe(screen).attribute("data-width")).toBe("232");
    expect(storage.store.get(STORAGE_KEY)).toBe("232");
  });

  test("a key press tells the server the new width", async () => {
    const { separator } = await handle();
    expect(document.cookie).toBeUndefined();
    await separator().keyDown("ArrowLeft");
    expect(document.cookie).toBe("sidebar_width=232; path=/; max-age=31536000; samesite=lax");
  });

  test("ArrowRight widens by 16, up to 480", async () => {
    const { screen, separator } = await handle("240");
    await separator().keyDown("ArrowRight");
    expect(probe(screen).attribute("data-width")).toBe("256");
    await separator().keyDown("End");
    await separator().keyDown("ArrowRight");
    expect(probe(screen).attribute("data-width")).toBe("480");
  });

  test("Home and End jump to the narrowest and widest panel", async () => {
    const { screen, separator } = await handle("272");
    await separator().keyDown("Home");
    expect(probe(screen).attribute("data-width")).toBe("224");
    expect(storage.store.get(STORAGE_KEY)).toBe("224");
    await separator().keyDown("End");
    expect(probe(screen).attribute("data-width")).toBe("480");
  });

  test("ArrowLeft at the narrowest width keeps the panel expanded at that width", async () => {
    const { screen, separator } = await handle("224");
    await separator().keyDown("ArrowLeft");
    expect(probe(screen).attribute("data-open")).toBe("true");
    expect(probe(screen).attribute("data-width")).toBe("224");
    expect(separator().attribute("aria-valuenow")).toBe("224");
  });

  test("Enter does not collapse the panel", async () => {
    const { screen, separator } = await handle();
    await separator().keyDown("Enter");
    expect(probe(screen).attribute("data-open")).toBe("true");
    expect(separator().attribute("aria-valuemin")).toBe("224");
  });

  test("ignores other keys", async () => {
    const { screen, separator } = await handle("272");
    await separator().keyDown("a");
    expect(probe(screen).attribute("data-width")).toBe("272");
    expect(probe(screen).attribute("data-open")).toBe("true");
  });

  test("is named in the language the app supplies", async () => {
    storage.store = new Map();
    const screen = await renderLive(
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
        {tree(<SidebarResizeHandle />)}
      </SkyLabelsProvider>
    );
    await screen.settle();
    expect(screen.byAttribute("role", "separator")[0]!.attribute("aria-label")).toBe(
      "Zijbalk vergroten of verkleinen"
    );
  });
});
