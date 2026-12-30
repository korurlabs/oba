import { AppMarkSvg, MARK_DEEP, type AppMarkProps } from "./app-mark";

/** The Mail mark: a closed envelope with its flap down. */
export function MailMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <rect x="2" y="4.5" width="20" height="15" rx="2.5" />
      <path
        {...MARK_DEEP}
        d="M2.6 5.6A2.5 2.5 0 0 1 4.5 4.5H19.5A2.5 2.5 0 0 1 21.4 5.6L13.3 12.6A2 2 0 0 1 10.7 12.6Z"
      />
    </AppMarkSvg>
  );
}
