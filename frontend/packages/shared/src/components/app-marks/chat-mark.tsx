import { AppMarkSvg, MARK_DEEP, type AppMarkProps } from "./app-mark";

/** The Chat mark: two speech bubbles answering each other. */
export function ChatMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path d="M3.5 2.5H15.5L17 4V12.5L15.5 14H8.5L4.5 17.5V14H3.5L2 12.5V4Z" />
      <path {...MARK_DEEP} d="M10 9H20.5L22 10.5V17.5L20.5 19H19.5V22.5L15.5 19H10L8.5 17.5V10.5Z" />
    </AppMarkSvg>
  );
}
