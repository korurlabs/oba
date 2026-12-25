import { AppMarkSvg, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Vault mark: a safe with its dial and feet, for the secrets in the app. */
export function VaultMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        {...MARK_BODY}
        d="M5 3.5H19A2 2 0 0 1 21 5.5V17.5A2 2 0 0 1 19 19.5H5A2 2 0 0 1 3 17.5V5.5A2 2 0 0 1 5 3.5Z"
      />
      <path d="M6.5 19.5V21.5M17.5 19.5V21.5M11 15A3.5 3.5 0 1 0 11 8A3.5 3.5 0 1 0 11 15ZM11 8V6.7M11 15V16.3M7.5 11.5H6.2M14.5 11.5H15.8M18.3 9.5V13.5" />
    </AppMarkSvg>
  );
}
