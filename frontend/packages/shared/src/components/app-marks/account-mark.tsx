import { AppMarkSvg, MARK_ACCENT, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Account mark: a person's head and shoulders, for the pages a user keeps about themselves. */
export function AccountMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path {...MARK_ACCENT} d="M12 11.5A4.25 4.25 0 1 0 12 3A4.25 4.25 0 1 0 12 11.5Z" />
      <path {...MARK_BODY} d="M3.5 21A8.5 7 0 0 1 20.5 21Z" />
    </AppMarkSvg>
  );
}
