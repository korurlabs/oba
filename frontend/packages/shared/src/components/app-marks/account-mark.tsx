import { AppMarkSvg, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Account mark: a person in a circle, like the avatar of a user's own profile. */
export function AccountMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path {...MARK_BODY} d="M12 21.5A9.5 9.5 0 1 0 12 2.5A9.5 9.5 0 1 0 12 21.5Z" />
      <path d="M12 13A3.3 3.3 0 1 0 12 6.4A3.3 3.3 0 1 0 12 13ZM5.8 19.1A6.6 6.6 0 0 1 18.2 19.1" />
    </AppMarkSvg>
  );
}
