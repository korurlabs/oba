import { AppMarkSvg, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Pages mark: a written page with a folded corner, for the documents in the app. */
export function KalkanMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path {...MARK_BODY} d="M7 3H14L19 8V19A2 2 0 0 1 17 21H7A2 2 0 0 1 5 19V5A2 2 0 0 1 7 3Z" />
      <path d="M14 3V8H19M8.5 12.5H15.5M8.5 16.5H13" />
    </AppMarkSvg>
  );
}
