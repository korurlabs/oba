import { AppMarkSvg, MARK_DEEP, type AppMarkProps } from "./app-mark";

/** The Drive mark: a folder with its tab, for the files the app keeps. */
export function DriveMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path {...MARK_DEEP} d="M2 4.5L3.5 3H9.5L12 5.5H22V10H2Z" />
      <path d="M2 8.5H22V19.5L20.5 21H3.5L2 19.5Z" />
    </AppMarkSvg>
  );
}
