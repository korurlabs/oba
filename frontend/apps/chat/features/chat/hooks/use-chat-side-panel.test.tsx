import { afterEach, describe, expect, test } from "bun:test";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import { useChatSidePanel } from "./use-chat-side-panel";

let threadsClosed = 0;

function Panel({ threadOpen = false, ...search }: { threadOpen?: boolean; searchText?: string | null; searchFieldInPanel?: boolean }) {
  const { panel, toggle, open: openPanel, closeSearch } = useChatSidePanel({ threadOpen, onCloseThread: () => (threadsClosed += 1), ...search });
  return (
    <>
      <output>{panel ?? "none"}</output>
      <button onClick={() => toggle("members")}>Toggle members</button>
      <button onClick={() => toggle("pins")}>Toggle pins</button>
      <button onClick={() => openPanel("search")}>Type a search</button>
      <button onClick={closeSearch}>Clear the search</button>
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
    expect(shown(await open(<Panel searchText="release" />, true))).toBe("search");
  });

  test("brings back no empty search when its text is cleared behind an open thread", async () => {
    const screen = await open(<Panel searchText="release" />, true);
    await screen.rerender(<Panel searchText="release" threadOpen />);
    await press(screen, "Clear the search");
    await screen.rerender(<Panel searchText={null} />);
    expect(shown(screen)).toBe("members");
  });

  test("closes the search when another channel's link drops its text", async () => {
    const screen = await open(<Panel searchText="release" />, true);
    await screen.rerender(<Panel searchText={null} />);
    expect(shown(screen)).toBe("members");
  });

  test("keeps the search that is being typed, and on a phone the one without a text", async () => {
    const screen = await open(<Panel searchText={null} />, true);
    await press(screen, "Type a search");
    expect(shown(screen)).toBe("search");
    await screen.rerender(<Panel searchText="release" searchFieldInPanel />);
    await screen.rerender(<Panel searchText={null} searchFieldInPanel />);
    expect(shown(screen)).toBe("search");
  });

  test("clearing the search leaves another panel alone", async () => {
    const screen = await open(<Panel />, true);
    await press(screen, "Toggle pins");
    await press(screen, "Clear the search");
    expect(shown(screen)).toBe("pins");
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
