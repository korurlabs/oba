import { AppMarkSvg, MARK_DEEP, type AppMarkProps } from "./app-mark";

/** The Relations mark: two overlapping circles, for the ties with customers and suppliers. */
export function RelationsMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <circle cx="8.25" cy="12" r="7" />
      <circle cx="15.75" cy="12" r="7" />
      <path {...MARK_DEEP} d="M12 6.09A7 7 0 0 1 12 17.91A7 7 0 0 1 12 6.09Z" />
    </AppMarkSvg>
  );
}
