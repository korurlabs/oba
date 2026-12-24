import { AppMarkSvg, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Relations mark: two people, for the customers and suppliers in the app. */
export function OtakMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path {...MARK_BODY} d="M9 11.5A3.5 3.5 0 1 0 9 4.5A3.5 3.5 0 1 0 9 11.5Z" />
      <path {...MARK_BODY} d="M2.5 19.5V18.5A4 4 0 0 1 6.5 14.5H11.5A4 4 0 0 1 15.5 18.5V19.5Z" />
      <path d="M15.5 4.8A3.5 3.5 0 0 1 15.5 11.2M18 14.8A4 4 0 0 1 21.5 18.7V19.5" />
    </AppMarkSvg>
  );
}
