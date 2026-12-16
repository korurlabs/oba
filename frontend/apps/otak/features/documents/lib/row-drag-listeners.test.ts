import { describe, expect, test } from "bun:test";
import type { SyntheticEvent } from "react";
import { ownDomDragListeners } from "./row-drag-listeners";

/** A DOM node as far as the guard reads it: its parent, and what it contains. */
class TreeNode {
  parentNode: TreeNode | null = null;

  append(child: TreeNode): TreeNode {
    child.parentNode = this;
    return child;
  }

  contains(other: TreeNode | null): boolean {
    for (let node = other; node !== null; node = node.parentNode) if (node === this) return true;
    return false;
  }
}

// body
//   table > row > cell
//   dialog > input   (the rename dialog, portalled onto the body)
const body = new TreeNode();
const row = body.append(new TreeNode()).append(new TreeNode());
const cell = row.append(new TreeNode());
const renameInput = body.append(new TreeNode()).append(new TreeNode());

/** A press as React hands it to the row: the row as currentTarget, wherever it began. */
function pressOnRow(target: TreeNode): SyntheticEvent {
  return { currentTarget: row, target } as unknown as SyntheticEvent;
}

type RowListeners = {
  onMouseDown: (event: SyntheticEvent) => void;
  onTouchStart: (event: SyntheticEvent) => void;
};

function guardedRow(): { started: SyntheticEvent[]; listeners: RowListeners } {
  const started: SyntheticEvent[] = [];
  const listeners = ownDomDragListeners({
    onMouseDown: (event: SyntheticEvent) => started.push(event),
    onTouchStart: (event: SyntheticEvent) => started.push(event),
  }) as RowListeners;
  return { started, listeners };
}

describe("ownDomDragListeners", () => {
  test("a press on the row starts a drag", () => {
    const { started, listeners } = guardedRow();
    const event = pressOnRow(cell);

    listeners.onMouseDown(event);
    listeners.onTouchStart(event);

    expect(started).toEqual([event, event]);
  });

  test("a press inside the open rename dialog does not start a drag", () => {
    const { started, listeners } = guardedRow();

    listeners.onMouseDown(pressOnRow(renameInput));
    listeners.onTouchStart(pressOnRow(renameInput));

    expect(started).toEqual([]);
  });

  test("a row that cannot drag stays without listeners", () => {
    expect(ownDomDragListeners(undefined)).toBeUndefined();
  });
});
