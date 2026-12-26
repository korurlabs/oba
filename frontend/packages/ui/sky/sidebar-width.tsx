"use client";

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type CSSProperties,
  type KeyboardEvent as ReactKeyboardEvent,
  type PointerEvent as ReactPointerEvent,
  type ReactNode,
} from "react";

import { cn } from "../src/lib/utils";
import { useSkyLabels } from "./labels";
import {
  clampSidebarWidth,
  parseSidebarWidth,
  SIDEBAR_WIDTH_DEFAULT_PX,
  SIDEBAR_WIDTH_MAX_PX,
  SIDEBAR_WIDTH_MIN_PX,
  writeWidthCookie,
} from "./menu-state";
import { useSidebar } from "./sidebar";

/** One arrow-key press on the resize handle changes the width by this much. */
export const SIDEBAR_WIDTH_KEY_STEP_PX = 16;

function readStoredWidth(storageKey: string, minWidth: number): number | null {
  try {
    return parseSidebarWidth(window.localStorage.getItem(storageKey), minWidth);
    // eslint-disable-next-line no-empty -- reason: the sidebar width is a per-viewer convenience; the sidebar keeps the default or current width and keeps working
  } catch {}
  return null;
}

function writeStoredWidth(storageKey: string, width: number): void {
  try {
    window.localStorage.setItem(storageKey, String(width));
    // eslint-disable-next-line no-empty -- reason: the sidebar width is a per-viewer convenience; the sidebar keeps the default or current width and keeps working
  } catch {}
}

/**
 * Width of the expanded desktop sidebar in px: the viewer's own choice,
 * remembered in this browser only under `storageKey`, or the shared default.
 * Each app keeps its own key, so a width chosen in one app does not move the
 * menu of another. Storage is read after mount, because the server render has
 * no access to it; `isRestored` turns true in the render that applies the
 * stored width. A cookie carries the same width to the server, which passes it
 * back as `initialWidth`, so the first paint already has it. A stored value
 * that is not a number falls back to the default, one out of range is clamped.
 * When storage is unavailable a chosen width lasts until the page is left.
 *
 * An app whose menu holds long names, such as page titles, passes a wider
 * `defaultWidth`; it applies until the viewer chooses a width.
 *
 * `preview` changes the width without remembering it (every pointer move of a
 * drag); `commit` changes and remembers it.
 */
export function useSidebarWidth(
  storageKey: string,
  defaultWidth: number = SIDEBAR_WIDTH_DEFAULT_PX,
  initialWidth: number | null = null,
  minWidth: number = SIDEBAR_WIDTH_MIN_PX
): {
  width: number;
  isRestored: boolean;
  preview: (width: number) => void;
  commit: (width: number) => void;
} {
  const [width, setWidth] = useState(() =>
    clampSidebarWidth(initialWidth ?? defaultWidth, minWidth)
  );
  const [isRestored, setIsRestored] = useState(false);

  useEffect(() => {
    const storedWidth = readStoredWidth(storageKey, minWidth);
    // The server render has no storage, so the stored width can only replace
    // the default after mount; reading it during render would not hydrate.
    // eslint-disable-next-line react-hooks/set-state-in-effect -- reason: one render after mount applies the stored width
    setWidth(storedWidth ?? clampSidebarWidth(defaultWidth, minWidth));
    if (storedWidth !== null) writeWidthCookie(storedWidth);
    setIsRestored(true);
  }, [storageKey, defaultWidth, minWidth]);

  const preview = useCallback(
    (next: number) => setWidth(clampSidebarWidth(next, minWidth)),
    [minWidth]
  );

  const commit = useCallback(
    (next: number) => {
      const clamped = clampSidebarWidth(next, minWidth);
      setWidth(clamped);
      writeStoredWidth(storageKey, clamped);
      writeWidthCookie(clamped);
    },
    [storageKey, minWidth]
  );

  return { width, isRestored, preview, commit };
}

interface SidebarWidthContextValue {
  /** Width of the expanded desktop sidebar in px. */
  width: number;
  /** The narrowest width a viewer can drag to, in px. */
  minWidth: number;
  /** Changes the width without remembering it. */
  preview: (width: number) => void;
  /** Changes the width and remembers it for this browser. */
  commit: (width: number) => void;
  setResizing: (resizing: boolean) => void;
  /** Style for the sidebar provider: the chosen width as `--sidebar-width`. */
  providerStyle: CSSProperties;
  /** Classes for the sidebar provider: no width animation and a resize cursor while needed. */
  providerClassName: string;
}

const SidebarWidthContext = createContext<SidebarWidthContextValue | null>(null);

/**
 * The sidebar width the viewer chooses by dragging the sidebar's edge. It
 * sits above the sidebar provider, which takes `providerStyle` and
 * `providerClassName`: the width reaches the primitive through
 * `--sidebar-width`, so the icon mode and the mobile sheet keep their own
 * widths.
 *
 * The primitive animates width changes. While the edge is dragged the
 * animation is switched off, so the sidebar and the content panel follow the
 * pointer instead of trailing it. It is also off until the stored width has
 * been painted once, so a reload does not animate from the default width to
 * the stored one.
 */
export function SidebarWidthProvider({
  storageKey,
  defaultWidth,
  initialWidth,
  minWidth = SIDEBAR_WIDTH_MIN_PX,
  children,
}: {
  /** Where this browser remembers the width; one key per app. */
  storageKey: string;
  /** Width in px before the viewer chooses one; the shared default when left out. */
  defaultWidth?: number;
  /** The remembered width the server read from the request, so the first paint has it. */
  initialWidth?: number | null;
  /** The narrowest width in px a viewer can drag to; the shared limit when left out. */
  minWidth?: number;
  children: ReactNode;
}) {
  const { width, isRestored, preview, commit } = useSidebarWidth(
    storageKey,
    defaultWidth,
    initialWidth,
    minWidth
  );
  const [isResizing, setResizing] = useState(false);
  const [isSettled, setIsSettled] = useState(false);

  useEffect(() => {
    if (!isRestored) return;
    // Two frames: the first paints the restored width, the second turns the
    // animation back on after that paint.
    let secondFrame = 0;
    const firstFrame = window.requestAnimationFrame(() => {
      secondFrame = window.requestAnimationFrame(() => setIsSettled(true));
    });
    return () => {
      window.cancelAnimationFrame(firstFrame);
      window.cancelAnimationFrame(secondFrame);
    };
  }, [isRestored]);

  const value = useMemo<SidebarWidthContextValue>(
    () => ({
      width,
      minWidth,
      preview,
      commit,
      setResizing,
      providerStyle: { "--sidebar-width": `${width}px` } as CSSProperties,
      providerClassName: cn(
        (isResizing || !isSettled) &&
          "[&_[data-slot=sidebar-container]]:transition-none [&_[data-slot=sidebar-gap]]:transition-none",
        isResizing && "cursor-col-resize select-none"
      ),
    }),
    [width, minWidth, preview, commit, isResizing, isSettled]
  );

  return <SidebarWidthContext.Provider value={value}>{children}</SidebarWidthContext.Provider>;
}

export function useSidebarWidthContext(): SidebarWidthContextValue {
  const context = useContext(SidebarWidthContext);
  if (!context) {
    throw new Error("useSidebarWidthContext must be used within a SidebarWidthProvider.");
  }
  return context;
}

interface DragState {
  pointerId: number;
  startX: number;
  /** Rendered width of the sidebar when the drag began. */
  startWidth: number;
  /** Last width shown during the drag, remembered when the drag ends. */
  width: number;
}

/**
 * The drag-to-resize edge of the desktop menu panel, a window splitter
 * between the menu and the page. The app shell draws it in place of the
 * primitive's rail, inside the sidebar container whose width it measures.
 *
 * Dragging changes the width live between the minimum and the maximum, and
 * the width is remembered when the drag ends. The handle only resizes: the
 * menu stays expanded on a wide window, so a drag past the minimum holds at
 * the minimum and a click does nothing.
 *
 * The phone layout shows the sidebar as a sheet of fixed width, and the icon
 * mode has no width to choose, so there is no handle in either.
 */
export function SidebarResizeHandle() {
  const { resizeMenu } = useSkyLabels();
  const { open, isMobile } = useSidebar();
  const { width, minWidth, preview, commit, setResizing } = useSidebarWidthContext();
  const dragRef = useRef<DragState | null>(null);
  const [dragging, setDragging] = useState(false);

  if (isMobile || !open) return null;

  const onPointerDown = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (event.button !== 0) return;
    event.preventDefault();
    const container = event.currentTarget.closest('[data-slot="sidebar-container"]');
    event.currentTarget.setPointerCapture(event.pointerId);
    dragRef.current = {
      pointerId: event.pointerId,
      startX: event.clientX,
      startWidth: container ? container.getBoundingClientRect().width : width,
      width,
    };
    setDragging(true);
    setResizing(true);
  };

  const onPointerMove = (event: ReactPointerEvent<HTMLDivElement>) => {
    const drag = dragRef.current;
    if (drag?.pointerId !== event.pointerId) return;
    drag.width = clampSidebarWidth(drag.startWidth + event.clientX - drag.startX, minWidth);
    preview(drag.width);
  };

  const endDrag = (event: ReactPointerEvent<HTMLDivElement>) => {
    const drag = dragRef.current;
    if (drag?.pointerId !== event.pointerId) return;
    commit(drag.width);
    dragRef.current = null;
    setDragging(false);
    setResizing(false);
  };

  const onKeyDown = (event: ReactKeyboardEvent<HTMLDivElement>) => {
    switch (event.key) {
      case "ArrowLeft":
        commit(width - SIDEBAR_WIDTH_KEY_STEP_PX);
        break;
      case "ArrowRight":
        commit(width + SIDEBAR_WIDTH_KEY_STEP_PX);
        break;
      case "Home":
        commit(minWidth);
        break;
      case "End":
        commit(SIDEBAR_WIDTH_MAX_PX);
        break;
      default:
        return;
    }
    event.preventDefault();
  };

  return (
    <div
      role="separator"
      aria-orientation="vertical"
      aria-label={resizeMenu}
      aria-valuemin={minWidth}
      aria-valuemax={SIDEBAR_WIDTH_MAX_PX}
      aria-valuenow={width}
      tabIndex={0}
      title={resizeMenu}
      data-sidebar="rail"
      data-resizing={dragging}
      onPointerDown={onPointerDown}
      onPointerMove={onPointerMove}
      onPointerUp={endDrag}
      onPointerCancel={endDrag}
      onKeyDown={onKeyDown}
      className={cn(
        "absolute inset-y-0 z-20 flex w-4 -translate-x-1/2 cursor-col-resize touch-none group-data-[side=left]:-right-4",
        // The attached menu ends in a line of the border colour, so its edge lights up in another one.
        "hover:after:bg-ring/40 data-[resizing=true]:after:bg-ring/40 after:absolute after:inset-y-0 after:left-1/2 after:w-[2px]",
        "group-data-[variant=floating]:hover:after:bg-sidebar-border group-data-[variant=floating]:data-[resizing=true]:after:bg-sidebar-border",
        "focus-visible:after:bg-primary focus-visible:outline-none"
      )}
    />
  );
}
