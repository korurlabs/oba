import { AppMarkSvg, MARK_DEEP, type AppMarkProps } from "./app-mark";

/**
 * The Work mark: three columns of a board, emptying as the work in them gets
 * done. Their slanted ends repeat the key teeth of the Korur Pass mark.
 */
export function WorkMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path d="M3.5 3H7.8V19.25L2 21.5V4.5Z" />
      <path {...MARK_DEEP} d="M9.1 3H14.9V13.25L9.1 15.5Z" />
      <path d="M16.2 3H22V9.25L16.2 11.5Z" />
    </AppMarkSvg>
  );
}
