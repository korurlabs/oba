import { AppMarkSvg, MARK_ACCENT, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Vault mark: a safe with its dial and feet, for the secrets in the app. */
export function VaultMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        {...MARK_BODY}
        d="M4.5 3.5H19.5A1.5 1.5 0 0 1 21 5V18A1.5 1.5 0 0 1 19.5 19.5H4.5A1.5 1.5 0 0 1 3 18V5A1.5 1.5 0 0 1 4.5 3.5Z"
      />
      <path {...MARK_ACCENT} d="M11 15A3.5 3.5 0 1 0 11 8A3.5 3.5 0 1 0 11 15Z" />
      <path d="M6.5 19.5V21.5M17.5 19.5V21.5M18.3 9.5V13.5" />
    </AppMarkSvg>
  );
}
