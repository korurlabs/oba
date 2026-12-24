import { MARK_BLUE, viewBoxOf, type AppMarkProps, type MarkBox } from "./app-mark";

/** The letter's place in the Mail wordmark: the open envelope with the heavy stroke around it. */
export const MAIL_MARK_BOX: MarkBox = { x: 32, y: 18, width: 142, height: 134 };

/**
 * The Mail mark: an opened envelope with its letter standing out of it. The
 * envelope is a heavy outline, so it still reads at header height; the lines
 * of text on the letter are fine, like the inner lines of the other marks.
 */
export function MailMark(props: AppMarkProps) {
  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox={viewBoxOf(MAIL_MARK_BOX)}
      width={MAIL_MARK_BOX.width}
      height={MAIL_MARK_BOX.height}
      aria-hidden="true"
      focusable="false"
      {...props}
    >
      <g fill="none" stroke={MARK_BLUE} strokeLinecap="round" strokeLinejoin="round">
        {/* The envelope, its opened flap and the fold in front of the letter. */}
        <path strokeWidth={7} d="M36 66V148H170V66L103 22ZM36 66L103 112L170 66" />
        {/* The lines of text on the letter. */}
        <path strokeWidth={3} d="M82 62H124M90 74H116" />
      </g>
    </svg>
  );
}
