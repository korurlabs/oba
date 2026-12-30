import { AppMarkSvg, MARK_ACCENT, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Admin mark: a gear, for the people, devices and access set up in the app. */
export function AdminMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        {...MARK_BODY}
        d="M10.3 2.5H13.7L14.2 5.2L16.1 6.3L18.7 5.4L20.4 8.3L18.3 10.1V13.9L20.4 15.7L18.7 18.6L16.1 17.7L14.2 18.8L13.7 21.5H10.3L9.8 18.8L7.9 17.7L5.3 18.6L3.6 15.7L5.7 13.9V10.1L3.6 8.3L5.3 5.4L7.9 6.3L9.8 5.2Z"
      />
      <path {...MARK_ACCENT} d="M12 15A3 3 0 1 0 12 9A3 3 0 1 0 12 15Z" />
    </AppMarkSvg>
  );
}
