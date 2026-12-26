import { afterEach, beforeEach, describe, expect, test } from "bun:test";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import { useExistingPage } from "./use-existing-page";

type List = Parameters<typeof useExistingPage>[1];

const updates: unknown[][] = [];
/** One function for the visit, as the URL state gives it. */
const setPage = (...update: unknown[]) => {
  updates.push(update);
  return Promise.resolve();
};

function Probe({ page, list }: { page: number; list: List }) {
  return <p>{useExistingPage(page, list, setPage) ? "past the end" : "exists"}</p>;
}

const answer = (totalPages: number, state: Partial<List> = {}): List => ({
  data: { pagination: { totalPages } },
  isFetching: false,
  isPlaceholderData: false,
  ...state,
});
const goTo = (page: number) => [{ page }, { history: "replace" }];

beforeEach(() => {
  updates.length = 0;
});
afterEach(cleanup);

describe("useExistingPage", () => {
  test("a page that exists stays", async () => {
    const screen = await renderLive(<Probe page={2} list={answer(2)} />);
    expect(screen.text()).toBe("exists");
    expect(updates).toEqual([]);
  });

  test("goes to the last page once, also when the page renders again", async () => {
    const screen = await renderLive(<Probe page={99} list={answer(3)} />);
    await screen.rerender(<Probe page={99} list={answer(3)} />);
    expect(screen.text()).toBe("past the end");
    expect(updates).toEqual([goTo(3)]);
  });

  test("follows a list that shrinks meanwhile down to its first page, and stops there", async () => {
    const screen = await renderLive(<Probe page={99} list={answer(3)} />);
    await screen.rerender(<Probe page={3} list={answer(2)} />);
    await screen.rerender(<Probe page={2} list={answer(0)} />);
    await screen.rerender(<Probe page={1} list={answer(0)} />);
    expect(updates).toEqual([goTo(3), goTo(2), goTo(1)]);
    expect(screen.text()).toBe("exists");
  });

  test("waits for the answer to this page", async () => {
    const unknown = answer(1, { data: undefined, isFetching: true });
    const screen = await renderLive(<Probe page={4} list={unknown} />);
    // The rows of the page before, and those of the cache while they load again.
    await screen.rerender(<Probe page={4} list={answer(1, { isPlaceholderData: true })} />);
    await screen.rerender(<Probe page={4} list={answer(1, { isFetching: true })} />);
    expect(updates).toEqual([]);

    await screen.rerender(<Probe page={4} list={answer(4)} />);
    expect(updates).toEqual([]);
  });
});
