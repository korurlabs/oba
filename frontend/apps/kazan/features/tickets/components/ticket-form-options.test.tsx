import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import { useTicketTypeOptions } from "./ticket-form-options";

function TypeOptionValues() {
  const options = useTicketTypeOptions();
  return (
    <ul>
      {options.map((option) => (
        <li key={option.value}>{option.value}</li>
      ))}
    </ul>
  );
}

function renderTypeOptionValues(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="UTC">
      <TypeOptionValues />
    </NextIntlClientProvider>
  );
}

describe("useTicketTypeOptions", () => {
  test("offers neither DRILL nor INCIDENT", () => {
    const html = renderTypeOptionValues();
    expect(html).not.toContain("<li>DRILL</li>");
    expect(html).not.toContain("<li>INCIDENT</li>");
  });

  test("offers the generic types", () => {
    const html = renderTypeOptionValues();
    for (const type of ["BUG", "FEATURE", "TECH_DEBT", "IMPROVEMENT", "PROBLEM", "REFACTOR"]) {
      expect(html).toContain(`<li>${type}</li>`);
    }
  });
});
