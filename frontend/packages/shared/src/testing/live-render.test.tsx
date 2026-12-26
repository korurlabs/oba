import { afterEach, describe, expect, test } from "bun:test";
import { type MouseEvent, useEffect, useState } from "react";

import { cleanup, renderLive } from "./live-render";

afterEach(cleanup);

const effects: number[] = [];

function Counter({ label }: { label: string }) {
  const [count, setCount] = useState(0);
  useEffect(() => {
    effects.push(count);
  }, [count]);
  return (
    <div>
      <span>
        {label} {count}
      </span>
      <button onClick={() => setCount((value: number) => value + 1)} disabled={count >= 2}>
        More
      </button>
    </div>
  );
}

describe("renderLive", () => {
  test("keeps state across presses and runs effects", async () => {
    const screen = await renderLive(<Counter label="n" />);
    expect(screen.text()).toContain("n 0");
    await screen.byText("More")?.click();
    expect(screen.text()).toContain("n 1");
    expect(effects).toEqual([0, 1]);
    await screen.byText("More")?.click();
    expect(screen.byText("More")?.disabled).toBe(true);
    await screen.byText("More")?.click();
    expect(screen.text()).toContain("n 2");
  });

  test("a rerender with other props keeps the state of the same component", async () => {
    const screen = await renderLive(<Counter label="a" />);
    await screen.byText("More")?.click();
    await screen.rerender(<Counter label="b" />);
    expect(screen.text()).toContain("b 1");
  });
});

describe("click", () => {
  async function renderLink() {
    const clicks: MouseEvent[] = [];
    const auxClicks: MouseEvent[] = [];
    const screen = await renderLive(
      <a
        onClick={(event: MouseEvent) => {
          event.preventDefault();
          clicks.push(event);
        }}
        onAuxClick={(event: MouseEvent) => auxClicks.push(event)}
      >
        Open
      </a>
    );
    const link = screen.byText("Open");
    if (link === null) throw new Error("the link was not rendered");
    return { link, clicks, auxClicks };
  }

  test("presses the main button by default", async () => {
    const { link, clicks, auxClicks } = await renderLink();
    await link.click();
    expect(clicks.map((event: MouseEvent) => event.button)).toEqual([0]);
    expect(auxClicks).toHaveLength(0);
  });

  test("passes the modifiers and preventDefault to the handler", async () => {
    const { link, clicks } = await renderLink();
    let prevented = 0;
    await link.click({
      metaKey: true,
      ctrlKey: true,
      shiftKey: true,
      altKey: true,
      preventDefault: () => {
        prevented += 1;
      },
    });
    expect(clicks).toHaveLength(1);
    expect(clicks[0]).toMatchObject({
      button: 0,
      metaKey: true,
      ctrlKey: true,
      shiftKey: true,
      altKey: true,
    });
    expect(prevented).toBe(1);
  });

  test("another button runs onAuxClick and not onClick", async () => {
    const { link, clicks, auxClicks } = await renderLink();
    await link.click({ button: 1 });
    expect(auxClicks.map((event: MouseEvent) => event.button)).toEqual([1]);
    expect(clicks).toHaveLength(0);
  });
});

describe("cleanup", () => {
  test("puts the globals back", async () => {
    const before = typeof (globalThis as { document?: unknown }).document;
    await renderLive(<Counter label="x" />);
    expect(typeof (globalThis as { document?: unknown }).document).toBe("object");
    await cleanup();
    expect(typeof (globalThis as { document?: unknown }).document).toBe(before);
  });

  test("keeps window until the work a component queued before its unmount has run", async () => {
    const hasWindow = () => "window" in globalThis;
    const hadWindow = hasWindow();
    const seen: Array<{ kind: string; window: boolean }> = [];
    const record = (kind: string) => () => seen.push({ kind, window: hasWindow() });

    function QueuesOnUnmount() {
      useEffect(
        () => () => {
          setTimeout(() => {
            record("timer")();
            setTimeout(record("timer queued by it"), 0);
          }, 1);
        },
        []
      );
      return <p>Text</p>;
    }

    await renderLive(<QueuesOnUnmount />);
    await cleanup();

    expect(seen).toEqual([
      { kind: "timer", window: true },
      { kind: "timer queued by it", window: true },
    ]);
    expect(hasWindow()).toBe(hadWindow);
  });
});

describe("doubleClick", () => {
  async function doubleClicked(stopAtCell: boolean): Promise<string[]> {
    const ran: string[] = [];
    const screen = await renderLive(
      <div onDoubleClick={() => ran.push("row")}>
        <div
          onDoubleClick={(event) => {
            ran.push("cell");
            if (stopAtCell) event.stopPropagation();
          }}
        >
          <button onDoubleClick={() => ran.push("button")}>Open</button>
        </div>
      </div>
    );
    await screen.byText("Open")?.doubleClick();
    return ran;
  }

  test("runs the handlers from the element outwards", async () => {
    expect(await doubleClicked(false)).toEqual(["button", "cell", "row"]);
  });

  test("ends at the handler that stops the event", async () => {
    expect(await doubleClicked(true)).toEqual(["button", "cell"]);
  });
});
