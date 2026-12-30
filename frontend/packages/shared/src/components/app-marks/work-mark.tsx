import { AppMarkSvg, MARK_ACCENT, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Work mark: three columns of a board, emptying as the work in them gets done. */
export function WorkMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        {...MARK_BODY}
        d="M4 3H6A1.5 1.5 0 0 1 7.5 4.5V19.5A1.5 1.5 0 0 1 6 21H4A1.5 1.5 0 0 1 2.5 19.5V4.5A1.5 1.5 0 0 1 4 3Z"
      />
      <path
        {...MARK_BODY}
        d="M11 3H13A1.5 1.5 0 0 1 14.5 4.5V14.5A1.5 1.5 0 0 1 13 16H11A1.5 1.5 0 0 1 9.5 14.5V4.5A1.5 1.5 0 0 1 11 3Z"
      />
      <path
        {...MARK_ACCENT}
        d="M18 3H20A1.5 1.5 0 0 1 21.5 4.5V9.5A1.5 1.5 0 0 1 20 11H18A1.5 1.5 0 0 1 16.5 9.5V4.5A1.5 1.5 0 0 1 18 3Z"
      />
    </AppMarkSvg>
  );
}
