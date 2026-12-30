import { AppMarkSvg, MARK_DEEP, type AppMarkProps } from "./app-mark";

/** The Agents mark: a large and a small spark, the sign people know for an AI assistant. */
export function AgentsMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path d="M10 2.5Q11.3 11.2 19.5 12.5Q11.3 13.8 10 22.5Q8.7 13.8 0.5 12.5Q8.7 11.2 10 2.5Z" />
      <path {...MARK_DEEP} d="M19 1Q19.6 4.4 23 5Q19.6 5.6 19 9Q18.4 5.6 15 5Q18.4 4.4 19 1Z" />
    </AppMarkSvg>
  );
}
