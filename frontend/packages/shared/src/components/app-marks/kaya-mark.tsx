import { AppMarkSvg, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Agents mark: a robot head with its antenna, for the AI agents the app governs. */
export function KayaMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        {...MARK_BODY}
        d="M7 8H17A3 3 0 0 1 20 11V16A3 3 0 0 1 17 19H7A3 3 0 0 1 4 16V11A3 3 0 0 1 7 8Z"
      />
      <path d="M12 8V4.8M12 4.8A1.1 1.1 0 1 0 12 2.6A1.1 1.1 0 1 0 12 4.8M9 12V13.5M15 12V13.5M10 16.2H14M1.8 12.5V14.5M22.2 12.5V14.5" />
    </AppMarkSvg>
  );
}
