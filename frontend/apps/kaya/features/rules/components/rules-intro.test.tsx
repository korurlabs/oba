import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";

import { RulesIntro } from "./rules-intro";

describe("RulesIntro", () => {
  test("sets a rule beside a skill and a guardrail, each with an example", () => {
    const html = renderToStaticMarkup(<RulesIntro />);
    expect(html).toContain("short do&#x27;s and don&#x27;ts");
    for (const term of ["Rule", "Skill", "Guardrail"]) {
      expect(html).toContain(`>${term}</dt>`);
    }
    expect(html).toContain("Example: Never edit an existing Flyway migration.");
    expect(html).toContain("a guardrail cannot");
  });
});
