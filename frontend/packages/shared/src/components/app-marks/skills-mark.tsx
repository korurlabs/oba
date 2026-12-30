import { AppMarkSvg, MARK_DEEP, MARK_LIGHT, type AppMarkProps } from "./app-mark";

/** The Skills mark: three stacked layers, for the skills and rules every agent builds on. */
export function SkillsMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path {...MARK_DEEP} d="M12 11.5L21.5 16.25L12 21L2.5 16.25Z" />
      <path d="M12 7.25L21.5 12L12 16.75L2.5 12Z" />
      <path {...MARK_LIGHT} d="M12 3L21.5 7.75L12 12.5L2.5 7.75Z" />
    </AppMarkSvg>
  );
}
