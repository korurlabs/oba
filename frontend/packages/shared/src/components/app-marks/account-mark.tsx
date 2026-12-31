import { AppMarkSvg, MARK_LIGHT, type AppMarkProps } from "./app-mark";

/** The Account mark: a person on a cut plate, for the signed-in user's own account. */
export function AccountMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path d="M5 2H19L22 5V19L19 22H5L2 19V5Z" />
      <path {...MARK_LIGHT} d="M8.5 7.55L10.55 5.5H13.45L15.5 7.55V10.45L13.45 12.5H10.55L8.5 10.45Z" />
      <path {...MARK_LIGHT} d="M6 22V18.5L8.5 14.5H15.5L18 18.5V22Z" />
    </AppMarkSvg>
  );
}
