import { MARK_BLUE, viewBoxOf, type AppMarkProps, type MarkBox } from "./app-mark";

/** The bubbles' place in the Chat wordmark: the two speech bubbles with the heavy stroke around them. */
export const CHAT_MARK_BOX: MarkBox = { x: 20, y: 26, width: 160, height: 134 };

/**
 * The Chat mark: two speech bubbles in conversation, a message in front and a
 * reply behind it that is still being typed. The bubbles are heavy outlines,
 * so the conversation still reads at header height; the lines of text and the
 * typing dots are fine, like the other marks.
 */
export function ChatMark(props: AppMarkProps) {
  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox={viewBoxOf(CHAT_MARK_BOX)}
      width={CHAT_MARK_BOX.width}
      height={CHAT_MARK_BOX.height}
      aria-hidden="true"
      focusable="false"
      {...props}
    >
      <g fill="none" stroke={MARK_BLUE} strokeLinecap="round" strokeLinejoin="round">
        {/* The message in front with its tail, and the visible part of the reply behind it, as heavy as the Kalkan shield's edge. */}
        <path
          strokeWidth={7}
          d="M38 30H120A14 14 0 0 1 134 44V94A14 14 0 0 1 120 108H66L42 132L48 108H38A14 14 0 0 1 24 94V44A14 14 0 0 1 38 30ZM134 70H164A12 12 0 0 1 176 82V124A12 12 0 0 1 164 136L170 154L146 136H108A12 12 0 0 1 96 124V108"
        />
        {/* The message's lines of text, as fine as the shield's inner lines. */}
        <path strokeWidth={3} d="M44 56H114M44 70H114M44 84H92" />
        {/* The reply's typing dots. */}
        <circle cx={120} cy={122} r={4} fill={MARK_BLUE} stroke="none" />
        <circle cx={136} cy={122} r={4} fill={MARK_BLUE} stroke="none" />
        <circle cx={152} cy={122} r={4} fill={MARK_BLUE} stroke="none" />
      </g>
    </svg>
  );
}
