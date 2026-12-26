import { afterEach, describe, expect, test } from "bun:test";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";

import { Probe, STORAGE_KEY, storage, tree } from "./sidebar-width-support";

const probe = (screen: Screen) => screen.byAttribute("data-probe", "")[0]!;

async function widthAfterRestore(stored: string | null): Promise<string | null> {
  storage.store = new Map(stored === null ? [] : [[STORAGE_KEY, stored]]);
  const screen = await renderLive(tree(<Probe />));
  await screen.settle();
  return probe(screen).attribute("data-width");
}

afterEach(async () => {
  storage.unavailable = false;
  await cleanup();
});

describe("SidebarWidthProvider", () => {
  test("starts at the 248 default when nothing is stored", async () => {
    expect(await widthAfterRestore(null)).toBe("248");
  });

  test("starts at the app's own default, and a stored width still wins", async () => {
    const widthWithDefault = async (stored: Array<[string, string]>, defaultWidth: number) => {
      storage.store = new Map(stored);
      const screen = await renderLive(tree(<Probe />, defaultWidth));
      await screen.settle();
      const width = probe(screen).attribute("data-width");
      await cleanup();
      return width;
    };
    expect(await widthWithDefault([], 300)).toBe("300");
    expect(await widthWithDefault([], 900)).toBe("480");
    expect(await widthWithDefault([[STORAGE_KEY, "250"]], 300)).toBe("250");
  });

  test("reads a stored width", async () => {
    expect(await widthAfterRestore("272")).toBe("272");
  });

  test("clamps a stored width to 224 at the low end", async () => {
    expect(await widthAfterRestore("100")).toBe("224");
  });

  test("clamps a stored width to 480 at the high end", async () => {
    expect(await widthAfterRestore("999")).toBe("480");
  });

  test("ignores a stored value that is not a number", async () => {
    expect(await widthAfterRestore("wide")).toBe("248");
    expect(await widthAfterRestore("")).toBe("248");
    expect(await widthAfterRestore("   ")).toBe("248");
    expect(await widthAfterRestore("NaN")).toBe("248");
  });

  test("keeps the default and works when storage is blocked", async () => {
    storage.unavailable = true;
    expect(await widthAfterRestore("272")).toBe("248");
  });

  test("hands the width to the sidebar as --sidebar-width", async () => {
    storage.store = new Map([[STORAGE_KEY, "250"]]);
    const screen = await renderLive(tree(<Probe />));
    await screen.settle();
    expect(probe(screen).attribute("data-css-width")).toBe("250px");
  });

  test("a stored width corrects the width the server read", async () => {
    storage.store = new Map([[STORAGE_KEY, "272"]]);
    const screen = await renderLive(tree(<Probe />, undefined, 320));
    await screen.settle();
    expect(probe(screen).attribute("data-width")).toBe("272");
  });

  test("a width the server read gives way to the default when none is stored", async () => {
    storage.store = new Map();
    const screen = await renderLive(tree(<Probe />, undefined, 320));
    await screen.settle();
    expect(probe(screen).attribute("data-width")).toBe("236");
  });

  // The stand-in document keeps the last string written as its cookie.
  test("a visit with a stored width tells the server that width for another year", async () => {
    await widthAfterRestore("272");
    expect(document.cookie).toBe("sidebar_width=272; path=/; max-age=31536000; samesite=lax");
  });

  test("a visit without a stored width writes no cookie", async () => {
    await widthAfterRestore(null);
    expect(document.cookie).toBeUndefined();
  });

  test("keeps each app's width under its own key", async () => {
    storage.store = new Map([["other-app-sidebar-width", "300"]]);
    const screen = await renderLive(tree(<Probe />));
    await screen.settle();
    expect(probe(screen).attribute("data-width")).toBe("248");
  });
});
