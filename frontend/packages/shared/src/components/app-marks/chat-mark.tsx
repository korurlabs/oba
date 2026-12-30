import { AppMarkSvg, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Chat mark: a round speech bubble with three dots, a message being typed. */
export function ChatMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path {...MARK_BODY} d="M4.6 15.8A8.5 8.5 0 1 1 9.1 19.5L3 21Z" />
      <circle cx="8" cy="11.5" r="1.2" fill="currentColor" stroke="none" />
      <circle cx="12" cy="11.5" r="1.2" fill="currentColor" stroke="none" />
      <circle cx="16" cy="11.5" r="1.2" fill="currentColor" stroke="none" />
    </AppMarkSvg>
  );
}
