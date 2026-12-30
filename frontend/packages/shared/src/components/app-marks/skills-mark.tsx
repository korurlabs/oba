import { AppMarkSvg, MARK_DEEP, MARK_LIGHT, type AppMarkProps } from "./app-mark";

/** The Skills mark: three stacked plates, for the skills and rules every agent builds on. */
export function SkillsMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path {...MARK_DEEP} d="M2 14.5L12 19L22 14.5V17L12 21.5L2 17Z" />
      <path d="M2 9.5L12 14L22 9.5V12L12 16.5L2 12Z" />
      <path {...MARK_LIGHT} d="M12 2L22 6.5L12 11L2 6.5Z" />
    </AppMarkSvg>
  );
}
