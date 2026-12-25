import { afterAll, afterEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactNode } from "react";
import type {
  DocumentTemplateListItem,
  DocumentType,
} from "@oba/shared/features/document-templates/schemas";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";

// A link of the app needs its router, which these parts do not test.
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ href, children, ...props }: { href: string; children: ReactNode }) => (
    <a href={href} {...props}>
      {children}
    </a>
  ),
}));
afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});
afterEach(cleanup);

const { TemplateCard } = await import("./template-card");
const { TemplateDetailsPanel } = await import("./template-details-panel");
const { TemplateTypeTabs } = await import("./template-type-tabs");
const tr = en.documentTemplates;

const template = (over: Partial<DocumentTemplateListItem> = {}): DocumentTemplateListItem => ({
  id: "t-1",
  name: "Service agreement",
  type: "CONTRACT",
  language: "NL",
  legalEntityId: "le-1",
  legalEntityShortName: "Sample Group",
  ready: true,
  updatedAt: "2024-11-03T09:00:00Z",
  ...over,
});

const render = (children: ReactNode) =>
  renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {children}
    </NextIntlClientProvider>
  );
const noop = () => undefined;

describe("TemplateCard", () => {
  test("names the template, its type, language, legal entity and last change", async () => {
    const screen = await render(
      <TemplateCard template={template()} selected={false} createHref={null} onSelect={noop} />
    );

    expect(screen.text()).toContain("ContractService agreementDutch, Sample Group, updated Nov 3");
    expect(screen.byTag("a")).toHaveLength(0);
  });

  test("a click selects it, and Use is a link of its own", async () => {
    let selections = 0;
    const screen = await render(
      <TemplateCard
        template={template()}
        selected
        createHref="/documents/new?template=t-1"
        onSelect={() => (selections += 1)}
      />
    );
    const card = screen.byTag("button")[0];
    await card?.click();

    expect(selections).toBe(1);
    expect(card?.attribute("aria-pressed")).toBe("true");
    const use = screen.byAttribute("aria-label", "Use Service agreement")[0];
    expect(use?.attribute("href")).toBe("/documents/new?template=t-1");
  });

  test("a template without its files says so", async () => {
    const screen = await render(
      <TemplateCard
        template={template({ ready: false })}
        selected={false}
        createHref={null}
        onSelect={noop}
      />
    );
    expect(screen.text()).toContain("Contract, needs files");
  });
});

describe("TemplateDetailsPanel", () => {
  test("an admin can use, edit, preview and delete the template", async () => {
    const done: string[] = [];
    const screen = await render(
      <TemplateDetailsPanel
        template={template({ legalEntityId: null, legalEntityShortName: null })}
        createHref="/documents/new?template=t-1"
        onPreview={() => done.push("preview")}
        onEdit={() => done.push("edit")}
        onDelete={() => done.push("delete")}
        onClose={() => done.push("close")}
      />
    );
    expect(screen.byText(tr.useTemplate)?.attribute("href")).toBe("/documents/new?template=t-1");
    expect(screen.byText(tr.legalEntityAll)).not.toBeNull();
    await screen.byText(tr.editAction)?.click();
    await screen.byText(tr.previewAction)?.click();
    await screen.byText(tr.deleteAction)?.click();
    await screen.byAttribute("aria-label", tr.closeDetails)[0]?.click();

    expect(done).toEqual(["edit", "preview", "delete", "close"]);
  });

  test("another member only previews it", async () => {
    const screen = await render(
      <TemplateDetailsPanel
        template={template()}
        createHref={null}
        onPreview={noop}
        onEdit={null}
        onDelete={null}
        onClose={noop}
      />
    );
    expect(screen.byText(tr.previewAction)).not.toBeNull();
    for (const text of [tr.useTemplate, tr.editAction, tr.deleteAction]) {
      expect(screen.byText(text)).toBeNull();
    }
  });
});

describe("TemplateTypeTabs", () => {
  test("counts the types that have templates and leaves the others out", async () => {
    const chosen: (DocumentType | null)[] = [];
    const screen = await render(
      <TemplateTypeTabs
        templates={[template(), template({ id: "t-2" }), template({ id: "t-3", type: "NDA" })]}
        type="CONTRACT"
        onChange={(type) => chosen.push(type)}
      />
    );
    const tabs = screen.byTag("button");
    expect(tabs.map((tab) => tab.text)).toEqual(["All3", "NDA1", "Contract2"]);
    expect(tabs.map((tab) => tab.attribute("aria-pressed"))).toEqual(["false", "false", "true"]);

    await tabs[1]?.click();
    await tabs[0]?.click();
    expect(chosen).toEqual(["NDA", null]);
  });

  test("the open type stays when nothing is left of it", async () => {
    const screen = await render(<TemplateTypeTabs templates={[]} type="NDA" onChange={noop} />);
    expect(screen.byTag("button").map((tab) => tab.text)).toEqual(["All0", "NDA0"]);
  });

  test("names every type without a number when not all templates are loaded", async () => {
    const screen = await render(<TemplateTypeTabs templates={null} type={null} onChange={noop} />);
    const texts = screen.byTag("button").map((tab) => tab.text);
    expect(texts[0]).toBe(tr.categories.all);
    expect(texts.slice(1).sort()).toEqual(Object.values(tr.types).sort());
  });
});
