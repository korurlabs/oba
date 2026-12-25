import { afterEach, describe, expect, test } from "bun:test";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import { useChatSidePanel, type ChatSidePanelKind } from "./use-chat-side-panel";

let threadsClosed = 0;

function Panel({ threadOpen = false, initial = null }: { threadOpen?: boolean; initial?: ChatSidePanelKind | null }) {
  const { panel, toggle } = useChatSidePanel({ threadOpen, onCloseThread: () => (threadsClosed += 1), initial });
  return (
    <>
      <output>{panel ?? "none"}</output>
      <button onClick={() => toggle("members")}>Toggle members</button>
      <button onClick={() => toggle("pins")}>Toggle pins</button>
    </>
  );
}

const shown = (screen: Screen) => screen.byTag("output")[0]?.text;
const press = (screen: Screen, name: string) => screen.byText(name)?.click();

/** Renders on a window of the given width class. */
async function open(element: Parameters<typeof renderLive>[0], wide: boolean): Promise<Screen> {
  const screen = await renderLive(<></>);
  window.matchMedia = () =>
    ({ matches: wide, addEventListener: () => undefined, removeEventListener: () => undefined }) as unknown as MediaQueryList;
  await screen.rerender(element);
  return screen;
}

describe("useChatSidePanel", () => {
  afterEach(cleanup);

  test("opens nothing by itself on a narrow window", async () => {
    const screen = await open(<Panel />, false);
    expect(shown(screen)).toBe("none");
    await press(screen, "Toggle members");
    expect(shown(screen)).toBe("members");
    await press(screen, "Toggle members");
    expect(shown(screen)).toBe("none");
  });

  test("shows the members on a wide window, and gives their place back when another panel closes", async () => {
    const screen = await open(<Panel />, true);
    expect(shown(screen)).toBe("members");
    await press(screen, "Toggle pins");
    expect(shown(screen)).toBe("pins");
    await press(screen, "Toggle pins");
    expect(shown(screen)).toBe("members");
  });

  test("opens at the search of a link", async () => {
    expect(shown(await open(<Panel initial="search" />, true))).toBe("search");
  });

  test("an open thread takes the place, and a panel closes the thread", async () => {
    const screen = await open(<Panel threadOpen />, true);
    expect(shown(screen)).toBe("none");
    await press(screen, "Toggle pins");
    expect(threadsClosed).toBe(1);
    await screen.rerender(<Panel />);
    expect(shown(screen)).toBe("pins");
  });

  test("keeps the members closed in the next channel", async () => {
    const screen = await open(<Panel />, true);
    await press(screen, "Toggle members");
    expect(shown(screen)).toBe("none");
    await screen.unmount();
    expect(shown(await open(<Panel />, true))).toBe("none");
  });
});
