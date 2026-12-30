import { AppMarkSvg, MARK_ACCENT, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Pages mark: an upright page with a folded corner, for the documents in the app. */
export function PagesMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        {...MARK_BODY}
        d="M7 2.5H14L19.5 8V19.5A2 2 0 0 1 17.5 21.5H7A2 2 0 0 1 5 19.5V4.5A2 2 0 0 1 7 2.5Z"
      />
      <path {...MARK_ACCENT} d="M14 2.5V8H19.5Z" />
      <path d="M8.5 13H16M8.5 17H13" />
    </AppMarkSvg>
  );
}
