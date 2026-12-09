type Term = { name: string; what: string; example: string };

/**
 * Rules, skills and guardrails are easy to mix up, so the help sets them side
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

/** What a rule is, and how it differs from a skill and a guardrail; the Rules page's info tip. */
export function RulesHelp() {
  return (
    <div className="flex flex-col gap-2 text-left text-balance">
      <p>
        Rules are short do&apos;s and don&apos;ts the agent must know before it starts. Claude Code
        gives them to the agent automatically.
      </p>
      <dl className="flex flex-col gap-2">
        {TERMS.map((term: Term) => (
          <div key={term.name}>
            <dt className="font-semibold">{term.name}</dt>
            <dd>
              {term.what} <span className="italic">Example: {term.example}</span>
            </dd>
          </div>
        ))}
      </dl>
      <p>
        In short: a do or don&apos;t that always applies is a rule, a how-to is a skill, and
        anything that must never happen and that code can detect is also a guardrail.
      </p>
    </div>
  );
}
