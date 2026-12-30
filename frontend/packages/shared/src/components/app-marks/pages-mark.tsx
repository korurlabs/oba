import { AppMarkSvg, MARK_DEEP, MARK_LIGHT, type AppMarkProps } from "./app-mark";

/** The Pages mark: a page with a folded corner, its lines cut like the key teeth of the Korur Pass mark. */
export function PagesMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path d="M4 2H14.5L20 7.5V22H5.5L4 20.5Z" />
      <path {...MARK_DEEP} d="M14.5 2L20 7.5H14.5Z" />
      <path {...MARK_LIGHT} d="M7 11H17L16.5 13.25H7Z" />
      <path {...MARK_LIGHT} d="M7 15.5H13.5L13 17.75H7Z" />
    </AppMarkSvg>
  );
}
