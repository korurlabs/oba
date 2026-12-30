import { AppMarkSvg, MARK_ACCENT, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Drive mark: a folder with its tab, for the files and templates in the app. */
export function DriveMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        {...MARK_ACCENT}
        d="M3 9V5.5A1.5 1.5 0 0 1 4.5 4H9.2L11.4 6.5H19.5A1.5 1.5 0 0 1 21 8V9Z"
      />
      <path {...MARK_BODY} d="M3 9H21V18.5A1.5 1.5 0 0 1 19.5 20H4.5A1.5 1.5 0 0 1 3 18.5Z" />
    </AppMarkSvg>
  );
}
