import { AppMarkSvg, MARK_ACCENT, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Relations mark: two overlapping circles, for the ties with customers and suppliers. */
export function RelationsMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path {...MARK_BODY} d="M8.25 18.75A6.75 6.75 0 1 0 8.25 5.25A6.75 6.75 0 1 0 8.25 18.75Z" />
      <path
        {...MARK_BODY}
        d="M15.75 18.75A6.75 6.75 0 1 0 15.75 5.25A6.75 6.75 0 1 0 15.75 18.75Z"
      />
      <path
        {...MARK_ACCENT}
        stroke="none"
        d="M12 6.39A6.75 6.75 0 0 1 12 17.61A6.75 6.75 0 0 1 12 6.39Z"
      />
    </AppMarkSvg>
  );
}
