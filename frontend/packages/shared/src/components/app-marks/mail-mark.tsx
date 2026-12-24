import { AppMarkSvg, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Mail mark: a closed envelope. */
export function MailMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        {...MARK_BODY}
        d="M5 5.5H19A2 2 0 0 1 21 7.5V16.5A2 2 0 0 1 19 18.5H5A2 2 0 0 1 3 16.5V7.5A2 2 0 0 1 5 5.5Z"
      />
      <path d="M3.6 7L12 13L20.4 7" />
    </AppMarkSvg>
  );
}
