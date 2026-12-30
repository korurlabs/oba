import { AppMarkSvg, MARK_DEEP, MARK_LIGHT, type AppMarkProps } from "./app-mark";

/** The Admin mark: a pointed shield with a check, for the people, devices and access the app keeps safe. */
export function AdminMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path d="M3 3.5L4.5 2H12V22.75L3 13Z" />
      <path {...MARK_DEEP} d="M12 2H19.5L21 3.5V13L12 22.75Z" />
      <path {...MARK_LIGHT} d="M8.3 10.1L10.7 12.5L15.7 7.5L17.25 9.05L10.7 15.6L6.75 11.65Z" />
    </AppMarkSvg>
  );
}
