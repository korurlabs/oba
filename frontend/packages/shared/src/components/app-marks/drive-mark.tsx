import { AppMarkSvg, MARK_DEEP, type AppMarkProps } from "./app-mark";

/** The Drive mark: a folder with its tab, for the files and templates in the app. */
export function DriveMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path {...MARK_DEEP} d="M2 5.5A2 2 0 0 1 4 3.5H9.2L11.4 6H20A2 2 0 0 1 22 8V11H2Z" />
      <path d="M2 9A1 1 0 0 1 3 8H21A1 1 0 0 1 22 9V18.5A2 2 0 0 1 20 20.5H4A2 2 0 0 1 2 18.5Z" />
    </AppMarkSvg>
  );
}
