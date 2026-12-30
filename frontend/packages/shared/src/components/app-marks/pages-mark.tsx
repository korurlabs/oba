import { AppMarkSvg, MARK_DEEP, MARK_LIGHT, type AppMarkProps } from "./app-mark";

/** The Pages mark: an upright page with a folded corner, for the documents in the app. */
export function PagesMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path d="M6.5 2H14L20 8V20A2 2 0 0 1 18 22H6.5A2 2 0 0 1 4.5 20V4A2 2 0 0 1 6.5 2Z" />
      <path {...MARK_DEEP} d="M14 2L20 8H15.5A1.5 1.5 0 0 1 14 6.5Z" />
      <rect {...MARK_LIGHT} x="7.5" y="12" width="9" height="2" rx="1" />
      <rect {...MARK_LIGHT} x="7.5" y="16" width="6" height="2" rx="1" />
    </AppMarkSvg>
  );
}
