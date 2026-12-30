import { AppMarkSvg, MARK_DEEP, type AppMarkProps } from "./app-mark";

/** The Work mark: three columns of a board, emptying as the work in them gets done. */
export function WorkMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <rect x="2" y="3" width="7" height="18" rx="2" />
      <rect x="15" y="3" width="7" height="8.5" rx="2" />
      <rect {...MARK_DEEP} x="8" y="3" width="8" height="13" rx="2" />
    </AppMarkSvg>
  );
}
