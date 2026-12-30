import { AppMarkSvg, MARK_DEEP, type AppMarkProps } from "./app-mark";

/** The Chat mark: two speech bubbles, a message and its answer. */
export function ChatMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path d="M5 2.5H14A3 3 0 0 1 17 5.5V11A3 3 0 0 1 14 14H8.5L4.5 17.5V14A3 3 0 0 1 2 11V5.5A3 3 0 0 1 5 2.5Z" />
      <path
        {...MARK_DEEP}
        d="M11.5 9H19A3 3 0 0 1 22 12V16A3 3 0 0 1 19.5 19V22L16 19H11.5A3 3 0 0 1 8.5 16V12A3 3 0 0 1 11.5 9Z"
      />
    </AppMarkSvg>
  );
}
