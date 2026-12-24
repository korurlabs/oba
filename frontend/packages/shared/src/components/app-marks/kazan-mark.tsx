import { AppMarkSvg, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Operate mark: a clipboard with a checklist, for the tickets and tasks in the app. */
export function KazanMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        {...MARK_BODY}
        d="M7 4.5H17A2 2 0 0 1 19 6.5V19A2 2 0 0 1 17 21H7A2 2 0 0 1 5 19V6.5A2 2 0 0 1 7 4.5Z"
      />
      <path d="M9 3H15V6H9ZM8 11L9.2 12.2L11.2 10M13.5 11.2H16M8 16L9.2 17.2L11.2 15M13.5 16.2H16" />
    </AppMarkSvg>
  );
}
