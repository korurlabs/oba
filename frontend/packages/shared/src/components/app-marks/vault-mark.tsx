import { AppMarkSvg, MARK_DEEP, MARK_LIGHT, type AppMarkProps } from "./app-mark";

/** The Vault mark: a safe with its dial and feet, for the secrets in the app. */
export function VaultMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <rect {...MARK_DEEP} x="5" y="18" width="3.5" height="4" rx="1" />
      <rect {...MARK_DEEP} x="15.5" y="18" width="3.5" height="4" rx="1" />
      <rect x="2.5" y="2.5" width="19" height="17" rx="2.5" />
      <circle {...MARK_LIGHT} cx="10.5" cy="11" r="4.5" />
      <circle {...MARK_DEEP} cx="10.5" cy="11" r="1.6" />
      <rect {...MARK_LIGHT} x="17" y="8" width="2" height="6" rx="1" />
    </AppMarkSvg>
  );
}
