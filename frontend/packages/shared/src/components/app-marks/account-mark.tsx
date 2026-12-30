import { AppMarkSvg, MARK_LIGHT, type AppMarkProps } from "./app-mark";

/** The Account mark: a person on a disc, like the avatar of a user's own profile. */
export function AccountMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <circle cx="12" cy="12" r="10" />
      <circle {...MARK_LIGHT} cx="12" cy="9.5" r="3.75" />
      <path {...MARK_LIGHT} d="M5.3 19.4A7.5 6 0 0 1 18.7 19.4A10 10 0 0 1 5.3 19.4Z" />
    </AppMarkSvg>
  );
}
