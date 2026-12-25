import { AppMarkSvg, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Drive mark: a folder, for the files and templates in the app. */
export function DriveMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        {...MARK_BODY}
        d="M3 8V17.5A2 2 0 0 0 5 19.5H19A2 2 0 0 0 21 17.5V9.5A2 2 0 0 0 19 7.5H12L10 5H5A2 2 0 0 0 3 7Z"
      />
      <path d="M3 11H21" />
    </AppMarkSvg>
  );
}
