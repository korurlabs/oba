import { MARK_BLUE, viewBoxOf, type AppMarkProps, type MarkBox } from "./app-mark";

/** The archive's place in the Drive wordmark: the folder and its pages with the heavy stroke around them. */
export const DRIVE_MARK_BOX: MarkBox = { x: 37, y: 14, width: 132, height: 147 };

/**
 * The Drive mark: a filing folder with two pages standing out of it, the
 * organization's archive of files and documents. The folder and the pages are
 * heavy outlines, so the archive still reads at header height; the folded
 * corner, the lines of text and the label are fine, like the other marks.
 */
export function DriveMark(props: AppMarkProps) {
  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox={viewBoxOf(DRIVE_MARK_BOX)}
      width={DRIVE_MARK_BOX.width}
      height={DRIVE_MARK_BOX.height}
      aria-hidden="true"
      focusable="false"
      {...props}
    >
      <g fill="none" stroke={MARK_BLUE} strokeLinecap="round" strokeLinejoin="round">
        {/* The folder with its tab and the two pages above it, as heavy as the Kalkan shield's edge. */}
        <path strokeWidth={7} d="M41 157V46H74L86 62H165V157ZM66 46V28H88M88 62V18H140L154 32V62" />
        {/* The front page's folded corner and lines of text, and the folder's label, as fine as the shield's inner lines. */}
        <path strokeWidth={3} d="M140 18V32H154M100 34H128M100 48H142M84 98H122V116H84Z" />
      </g>
    </svg>
  );
}
