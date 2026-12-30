import { AppMarkSvg, MARK_TONES, type AppMarkProps } from "./app-mark";

/** The Admin mark: a shield with a check, for the people, devices and access the app keeps safe. */
export function AdminMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path d="M12 1.75L20.5 5V11.5C20.5 16.6 17 20.6 12 22.25C7 20.6 3.5 16.6 3.5 11.5V5Z" />
      <path
        d="M8 12L11 15L16.25 9.25"
        fill="none"
        strokeWidth={2.5}
        strokeLinecap="round"
        strokeLinejoin="round"
        style={{ stroke: MARK_TONES.light }}
      />
    </AppMarkSvg>
  );
}
