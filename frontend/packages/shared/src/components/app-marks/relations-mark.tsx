import { AppMarkSvg, MARK_DEEP, type AppMarkProps } from "./app-mark";

/**
 * The Relations mark: two interlocking rings, for the ties with customers and
 * suppliers. The second ring lies over the first at the top; the last plane
 * puts the first ring back on top at the bottom, so the rings hold each other.
 */
export function RelationsMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        fillRule="evenodd"
        d="M2.38 9.31L6.18 5.5H11.57L15.38 9.31V14.69L11.57 18.5H6.18L2.38 14.69ZM5.62 13.35L7.53 15.25H10.22L12.12 13.35V10.65L10.22 8.75H7.53L5.62 10.65Z"
      />
      <path
        {...MARK_DEEP}
        fillRule="evenodd"
        d="M8.62 9.31L12.43 5.5H17.82L21.62 9.31V14.69L17.82 18.5H12.43L8.62 14.69ZM11.88 13.35L13.78 15.25H16.47L18.38 13.35V10.65L16.47 8.75H13.78L11.88 10.65Z"
      />
      <path d="M12 13.47L14.3 15.77L12 18.07L9.7 15.77Z" />
    </AppMarkSvg>
  );
}
