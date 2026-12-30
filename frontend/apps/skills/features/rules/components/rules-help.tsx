import { useTranslations } from "next-intl";

/**
 * Rules, skills and guardrails are easy to mix up, so the help sets them side
 * by side: what each one is, how it reaches the agent, and one example each.
 */
const TERMS = ["rule", "skill", "guardrail"] as const;

/** What a rule is, and how it differs from a skill and a guardrail; the Rules page's info tip. */
export function RulesHelp() {
  const t = useTranslations("rules.help");
  return (
    <div className="flex flex-col gap-2 text-left text-balance">
      <p>{t("intro")}</p>
      <dl className="flex flex-col gap-2">
        {TERMS.map((term) => (
          <div key={term}>
            <dt className="font-semibold">{t(`${term}.name`)}</dt>
            <dd>
              {t(`${term}.what`)}{" "}
              <span className="italic">{t("example", { example: t(`${term}.example`) })}</span>
            </dd>
          </div>
        ))}
      </dl>
      <p>{t("summary")}</p>
    </div>
  );
}
