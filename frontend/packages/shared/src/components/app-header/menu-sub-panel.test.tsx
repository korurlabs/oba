import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, test } from "bun:test";
import { GlobalRegistrator } from "@happy-dom/global-registrator";
import type { Root } from "react-dom/client";

import type { OrganizationSwitch } from "../../features/organizations/hooks/use-organization-switch";
import en from "../../locales/en.json";
import { Locale } from "../../types";

// The real Radix menu in a real document: what a key does is the point here.
// Radix and React look for the document while they load, so it comes first.
GlobalRegistrator.register();
const { act } = await import("react");
const { createRoot } = await import("react-dom/client");
const { NextIntlClientProvider } = await import("next-intl");
const { DropdownMenu, DropdownMenuContent, DropdownMenuTrigger } =
  await import("@oba/ui/components/dropdown-menu");
const { OrganizationMenuSection } = await import("./organization-menu-section");

const actGlobal = globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean };
const previousActEnvironment = actGlobal.IS_REACT_ACT_ENVIRONMENT;
const ROW_WIDTH = 260;
const ROW_HEIGHT = 64;

let root: Root;
let switchedTo: string[];
let createCalls: number;

beforeAll(() => {
  actGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  Object.defineProperty(HTMLElement.prototype, "offsetWidth", { get: () => ROW_WIDTH });
  Object.defineProperty(HTMLElement.prototype, "offsetHeight", { get: () => ROW_HEIGHT });
});
beforeEach(() => {
  switchedTo = [];
  createCalls = 0;
});
afterEach(async () => {
  await act(async () => root.unmount());
  document.body.innerHTML = "";
});
afterAll(async () => {
  actGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
  await GlobalRegistrator.unregister();
});

async function openMenu({
  width = 1440,
  ...changes
}: Partial<OrganizationSwitch> & { width?: number } = {}) {
  Object.assign(window, { innerWidth: width });
  const organizationSwitch: OrganizationSwitch = {
    organizations: [
      { id: "org-1", name: "Meridian Works" },
      { id: "org-2", name: "Blue Fen Logistics" },
      { id: "org-3", name: "Oakline Studio" },
    ],
    currentOrganizationId: "org-2",
    currentName: "Blue Fen Logistics",
    currentLabel: "Blue Fen Logistics",
    isBusy: false,
    switchTo: async (id) => {
      switchedTo.push(id);
    },
    createOrganization: () => {
      createCalls += 1;
    },
    ...changes,
  };
  const container = document.body.appendChild(document.createElement("div"));
  root = createRoot(container);
  await act(async () =>
    root.render(
      <NextIntlClientProvider locale={Locale.EN} messages={en} timeZone="UTC">
        <DropdownMenu>
          <DropdownMenuTrigger>Account</DropdownMenuTrigger>
          <DropdownMenuContent>
            <OrganizationMenuSection {...organizationSwitch} />
          </DropdownMenuContent>
        </DropdownMenu>
      </NextIntlClientProvider>
    )
  );
  const trigger = container.querySelector("button");
  await act(async () => trigger?.focus());
  await press("Enter");
}

async function press(key: string) {
  await act(async () => {
    document.activeElement?.dispatchEvent(
      new KeyboardEvent("keydown", { key, bubbles: true, cancelable: true })
    );
    await new Promise((resolve) => setTimeout(resolve, 20));
  });
}

const menus = () => document.querySelectorAll('[role="menu"]').length;
const focused = () => document.activeElement?.textContent;
const row = () => document.querySelector('[aria-haspopup="menu"][role="menuitem"]');

describe("the organization row of the account menu", () => {
  test("is named after the current organization and is the first item", async () => {
    await openMenu();
    expect(row()?.getAttribute("aria-label")).toBe("Organization: Blue Fen Logistics");
    expect(document.activeElement).toBe(row());
  });

  test("opens with the arrow key at the current organization, and Escape closes the menu level by level", async () => {
    await openMenu();
    await press("ArrowRight");
    expect(menus()).toBe(2);
    expect(focused()).toBe("Blue Fen Logistics");
    expect(document.activeElement?.getAttribute("aria-checked")).toBe("true");

    await press("Escape");
    expect(menus()).toBe(1);
    expect(document.activeElement).toBe(row());

    await press("Escape");
    expect(menus()).toBe(0);
  });

  test("the arrow keys and Enter switch to another organization", async () => {
    await openMenu();
    await press("ArrowRight");
    await press("ArrowDown");
    expect(focused()).toBe("Oakline Studio");
    await press("Enter");
    expect(switchedTo).toEqual(["org-3"]);
    expect(menus()).toBe(0);
  });

  test("ends with Create organization", async () => {
    await openMenu();
    await press("ArrowRight");
    await press("End");
    expect(focused()).toBe("Create organization");
    await press("Enter");
    expect(createCalls).toBe(1);
  });

  test("starts at the first organization while none is chosen", async () => {
    await openMenu({
      currentOrganizationId: null,
      currentName: null,
      currentLabel: "Select organization",
    });
    expect(row()?.textContent).toBe("Select organization");
    expect(row()?.hasAttribute("aria-label")).toBe(false);
    await press("ArrowRight");
    expect(focused()).toBe("Meridian Works");
  });

  test("offers only the creation while a switch is under way", async () => {
    await openMenu({ isBusy: true });
    await press("ArrowRight");
    expect(focused()).toBe("Create organization");
  });

  test("takes the width of its row on a phone, and its own beside the menu", async () => {
    const panelWidth = () =>
      document
        .querySelector<HTMLElement>('[data-slot="dropdown-menu-sub-content"]')
        ?.style.getPropertyValue("width");
    await openMenu({ width: 390 });
    await press("ArrowRight");
    expect(panelWidth()).toBe(`${ROW_WIDTH}px`);
    await act(async () => root.unmount());

    await openMenu();
    await press("ArrowRight");
    expect(panelWidth()).toBe("");
  });
});
