import { AppMarkSvg, MARK_DEEP, MARK_LIGHT, type AppMarkProps } from "./app-mark";

/**
 * The Vault mark: a heavy safe on its feet, with a keyhole dial and a handle
 * cut like the key teeth of the Korur Pass mark, for the secrets in the app.
 */
export function VaultMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path {...MARK_DEEP} d="M5 19H9V22H6L5 21Z" />
      <path {...MARK_DEEP} d="M15 19H19V21L18 22H15Z" />
      <path d="M4.5 2.5H19.5L21.5 4.5V17.5L19.5 19.5H4.5L2.5 17.5V4.5Z" />
      <path {...MARK_LIGHT} d="M5.5 8.93L8.43 6H12.57L15.5 8.93V13.07L12.57 16H8.43L5.5 13.07Z" />
      <path {...MARK_DEEP} d="M10.5 7.6L12.1 9.2L11.5 10.8L12.2 14H8.8L9.5 10.8L8.9 9.2Z" />
      <path {...MARK_LIGHT} d="M17 7.5H20L19.5 9.75H17Z" />
      <path {...MARK_LIGHT} d="M17 12.25H20L19.5 14.5H17Z" />
    </AppMarkSvg>
  );
}
