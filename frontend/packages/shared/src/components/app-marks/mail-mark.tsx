import { AppMarkSvg, MARK_DEEP, type AppMarkProps } from "./app-mark";

/** The Mail mark: a closed envelope with a hard flap. */
export function MailMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path d="M3.5 4.5H20.5L22 6V18L20.5 19.5H3.5L2 18V6Z" />
      <path {...MARK_DEEP} d="M2 6L3.5 4.5H20.5L22 6L12 14Z" />
    </AppMarkSvg>
  );
}
