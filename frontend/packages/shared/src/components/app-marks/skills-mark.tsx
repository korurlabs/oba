import { AppMarkSvg, MARK_ACCENT, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Skills mark: stacked layers, for the skills and rules every agent builds on. */
export function SkillsMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path {...MARK_BODY} d="M3 16L12 20.5L21 16" />
      <path {...MARK_BODY} d="M3 11.5L12 16L21 11.5" />
      <path {...MARK_ACCENT} d="M12 2.5L21 7L12 11.5L3 7Z" />
    </AppMarkSvg>
  );
}
