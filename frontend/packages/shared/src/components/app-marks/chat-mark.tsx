import { AppMarkSvg, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Chat mark: two speech bubbles, a message with a line of text and the reply behind it. */
export function ChatMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        {...MARK_BODY}
        d="M5 4H14A2 2 0 0 1 16 6V11A2 2 0 0 1 14 13H9L5.5 16V13H5A2 2 0 0 1 3 11V6A2 2 0 0 1 5 4Z"
      />
      <path d="M6.5 8.5H12.5" />
      <path d="M19 9A2 2 0 0 1 21 11V16A2 2 0 0 1 19 18H18.5V21L15 18H11.5A2 2 0 0 1 9.5 16" />
    </AppMarkSvg>
  );
}
