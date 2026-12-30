import { AppMarkSvg, MARK_DEEP, type AppMarkProps } from "./app-mark";

/**
 * The Agents mark: a four-point spark, split by a lightning cut like the one
 * in the Korur Pass mark, for the AI agents that do the work.
 */
export function AgentsMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path d="M12 1L14.6 9.4L11.4 11.4L12.6 12.6L9.4 14.6L1 12L9.4 9.4Z" />
      <path {...MARK_DEEP} d="M14.6 9.4L23 12L14.6 14.6L12 23L9.4 14.6L12.6 12.6L11.4 11.4Z" />
    </AppMarkSvg>
  );
}
