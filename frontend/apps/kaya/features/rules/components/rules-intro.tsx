import { RULES_SUMMARY } from "./rule-links";

type Term = { name: string; what: string; example: string };

/**
 * Rules, skills and guardrails are easy to mix up, so the page sets them side
 * by side: what each one is, how it reaches the agent, and one example each.
 */
const TERMS: readonly Term[] = [
  {
    name: "Rule",
    what: "A short must or must-not. Claude Code loads it on its own: at session start, or when the agent touches a file the rule's paths match. The agent cannot skip it, so keep it short.",
    example: "Never edit an existing Flyway migration.",
  },
  {
    name: "Skill",
    what: "The how-to: the steps for doing one kind of task right, following the conventions. The agent sees only its one-line description and opens it when a task needs it.",
    example: "How to write a Flyway migration.",
  },
  {
    name: "Guardrail",
    what: "A lock, not an instruction: code that checks every action and blocks a forbidden one. A rule can be ignored; a guardrail cannot.",
    example: "No git commit on the main branch.",
  },
];

/** The Rules page's lead: what a rule is, and how it differs from a skill and a guardrail. */
export function RulesIntro() {
  return (
    <div className="text-muted-foreground flex max-w-3xl flex-col gap-3">
      <p>{RULES_SUMMARY}</p>
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm">
        {TERMS.map((term: Term) => (
          <div key={term.name} className="contents">
            <dt className="text-foreground font-medium">{term.name}</dt>
            <dd>
              {term.what} <span className="italic">Example: {term.example}</span>
            </dd>
          </div>
        ))}
      </dl>
      <p className="text-sm">
        In short: a do or don&apos;t that always applies is a rule, a how-to is a skill, and
        anything that must never happen and that code can detect is also a guardrail. The other tabs
        list the agent files a release delivers besides rules.
      </p>
    </div>
  );
}
