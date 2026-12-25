import { AppMarkSvg, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Chat mark: a speech bubble with two lines of text. */
export function ChatMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        {...MARK_BODY}
        d="M5 4H19A2 2 0 0 1 21 6V15A2 2 0 0 1 19 17H12L7.5 20.8V17H5A2 2 0 0 1 3 15V6A2 2 0 0 1 5 4Z"
      />
      <path d="M7.5 8.7H16.5M7.5 12.3H13" />
    </AppMarkSvg>
  );
}
