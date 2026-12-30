import { AppMarkSvg, MARK_ACCENT, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Agents mark: a large and a small spark, the sign people know for an AI assistant. */
export function AgentsMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        {...MARK_BODY}
        d="M10.5 4C11 9.6 13.4 12 19 12.5C13.4 13 11 15.4 10.5 21C10 15.4 7.6 13 2 12.5C7.6 12 10 9.6 10.5 4Z"
      />
      <path
        {...MARK_ACCENT}
        d="M18.5 2.5C18.8 4.6 19.4 5.2 21.5 5.5C19.4 5.8 18.8 6.4 18.5 8.5C18.2 6.4 17.6 5.8 15.5 5.5C17.6 5.2 18.2 4.6 18.5 2.5Z"
      />
    </AppMarkSvg>
  );
}
