import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import type {
  OrganizationSwitch,
  OrganizationSwitchOptions,
} from "@oba/shared/features/organizations/hooks/use-organization-switch";

// A static render cannot open a menu, so the menu parts are stand-ins that
// render their children with the classes and states the dropdown hands them.
// The radio group keeps its value, so an item can be rendered checked as Radix
// does. Copies, not the namespaces: mock.module rewrites a loaded module in
// place, so the afterAll restore would otherwise put the mocks back for the
// files that run later.
const actualMenu = { ...(await import("@oba/ui/components/dropdown-menu")) };
const actualIntl = { ...(await import("next-intl")) };
const actualAuthReact = { ...(await import("next-auth/react")) };
const actualNext = { ...(await import("next/navigation")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualGetMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualSwitch = {
  ...(await import("@oba/shared/features/organizations/hooks/use-organization-switch")),
};

type PartProps = { children?: ReactNode; className?: string; disabled?: boolean };
type ItemProps = PartProps & {
  role?: string;
  "aria-checked"?: boolean;
  onSelect?: (event: Event) => void;
};
const part =
  (slot: string) =>
  ({ children, className }: PartProps) => (
    <div data-slot={slot} className={className}>
      {children}
    </div>
  );
let radioValue: string | undefined;
// The select handlers of the rendered items, so a test can choose one.
let selectHandlers: ((event: Event) => void)[] = [];

// The options the switch hook was asked with, what the menu did with it and what it answers.
let switchOptions: OrganizationSwitchOptions | undefined;
let onRadioChange: ((value: string) => void) | undefined;
const switchedTo: string[] = [];
let createCalls = 0;
const initialSwitch: OrganizationSwitch = {
  organizations: [
    { id: "org-1", name: "Meridian Works" },
    { id: "org-2", name: "Blue Fen Logistics" },
  ],
  currentOrganizationId: "org-1",
  currentName: "Meridian Works",
  currentLabel: "Meridian Works",
  isBusy: false,
  switchTo: async (organizationId) => {
    switchedTo.push(organizationId);
  },
  createOrganization: () => {
    createCalls += 1;
  },
};
let organizationSwitch = initialSwitch;

mock.module("@oba/ui/components/dropdown-menu", () => ({
  ...actualMenu,
  DropdownMenu: part("menu"),
  DropdownMenuTrigger: part("trigger"),
  DropdownMenuContent: part("content"),
  DropdownMenuLabel: part("label"),
  // Radix marks a disabled item with aria-disabled and data-disabled, and
  // leaves it out of keyboard focus.
  DropdownMenuItem: ({ children, className, disabled, role, onSelect, ...rest }: ItemProps) => {
    if (onSelect) selectHandlers.push(onSelect);
    return (
      <div
        data-slot="item"
        className={className}
        role={role}
        aria-checked={rest["aria-checked"]}
        aria-disabled={disabled || undefined}
        data-disabled={disabled ? "" : undefined}
      >
        {children}
      </div>
    );
  },
  DropdownMenuSeparator: ({ className }: PartProps) => (
    <hr data-slot="separator" className={className} />
  ),
  DropdownMenuSub: part("sub"),
  DropdownMenuSubTrigger: ({
    children,
    className,
    "aria-label": label,
  }: PartProps & { "aria-label"?: string }) => (
    <div data-slot="sub-trigger" aria-label={label} className={className}>
      {children}
    </div>
  ),
  DropdownMenuSubContent: part("sub-content"),
  DropdownMenuRadioGroup: (
    props: PartProps & {
      value?: string;
      onValueChange?: (value: string) => void;
      "aria-label"?: string;
    }
  ) => {
    radioValue = props.value;
    onRadioChange = props.onValueChange;
    return (
      <div data-slot="radio-group" aria-label={props["aria-label"]} className={props.className}>
        {props.children}
      </div>
    );
  },
  DropdownMenuRadioItem: ({
    children,
    className,
    value,
    disabled,
  }: PartProps & { value: string }) => (
    <div
      aria-disabled={disabled || undefined}
      data-slot="radio-item"
      data-value={value}
      data-state={value === radioValue ? "checked" : "unchecked"}
      className={className}
    >
      {children}
    </div>
  ),
}));
mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string, values?: Record<string, string>) =>
    values ? `${key} ${Object.values(values).join(", ")}` : key,
  useLocale: () => "nl",
}));
mock.module("next-auth/react", () => ({
  ...actualAuthReact,
  useSession: () => ({
    data: { user: { name: "Ada Lovelace", email: "ada@example.test" } },
    status: "authenticated",
  }),
}));
mock.module("next/navigation", () => ({
  ...actualNext,
  useRouter: () => ({ replace: () => undefined, refresh: () => undefined }),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ children, href }: { children?: ReactNode; href: string }) => (
    <a href={href}>{children}</a>
  ),
}));
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualGetMe,
  useGetMe: () => ({ data: undefined }),
}));
mock.module("@oba/shared/features/organizations/hooks/use-organization-switch", () => ({
  ...actualSwitch,
  useOrganizationSwitch: (options: OrganizationSwitchOptions) => {
    switchOptions = options;
    return organizationSwitch;
  },
}));

beforeEach(() => {
  organizationSwitch = initialSwitch;
  switchedTo.length = 0;
  createCalls = 0;
  selectHandlers = [];
});

afterAll(() => {
  mock.module(
    "@oba/shared/features/organizations/hooks/use-organization-switch",
    () => actualSwitch
  );
  mock.module("@oba/ui/components/dropdown-menu", () => actualMenu);
  mock.module("next-intl", () => actualIntl);
  mock.module("next-auth/react", () => actualAuthReact);
  mock.module("next/navigation", () => actualNext);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualGetMe);
});

const { ProfileDropdown } = await import("./profile-dropdown");
const { LanguageSwitcherSubMenu } = await import("../language-switcher");

function classesOf(html: string, slot: string): string[] {
  return [...html.matchAll(new RegExp(`data-slot="${slot}"[^>]*class="([^"]*)"`, "g"))].map(
    (match) => match[1] ?? ""
  );
}

const withLanguage = <LanguageSwitcherSubMenu supportedLocales={["en", "nl"]} label="language" />;

describe("ProfileDropdown", () => {
  const html = renderToStaticMarkup(<ProfileDropdown extraMenuContent={withLanguage} />);

  test("draws the menu as a plain rounded panel, without a grid", () => {
    const [content] = classesOf(html, "content");
    for (const name of ["rounded-[8px]", "border-app-menu-border", "bg-popover"]) {
      expect(content).toContain(name);
    }
    expect(html).not.toContain("linear-gradient");
  });

  test("highlights every working row, and parts only the groups", () => {
    const items = classesOf(html, "item");
    // Profile, Dark mode, Log out; Language is a submenu.
    expect(items).toHaveLength(3);
    for (const item of items) {
      expect(item).toContain("rounded-[6px]");
    }
    // Dark mode does nothing yet, so only the working rows take the highlight.
    for (const item of [items[0], items[2]]) {
      expect(item).toContain("focus:bg-app-menu-hover");
    }
    const separators = classesOf(html, "separator");
    // Name and email | Profile, Dark mode, Language | Log out.
    expect(separators).toHaveLength(2);
  });

  test("lists Profile, Dark mode, Language and Log out, and no Settings", () => {
    const order = ["profile", "darkMode", "language", "logOut"].map((key) =>
      html.search(new RegExp(`<span[^>]*>${key}</span>`))
    );
    expect(order[0]).toBeGreaterThan(-1);
    expect([...order].sort((a, b) => a - b)).toEqual(order);
    expect(html).not.toContain("settings");
  });

  test("links Profile to the given page", () => {
    const own = renderToStaticMarkup(
      <ProfileDropdown profileHref="https://account.example.test" />
    );
    expect(own).toContain('href="https://account.example.test"');
    expect(html).toContain('href="/profile"');
  });

  test("shows Dark mode as not available yet: disabled, switch off, marked Soon", () => {
    const row = html.match(
      /<div data-slot="item"[^>]*>(?:(?!data-slot="item").)*darkMode.*?<\/div>/
    )?.[0];
    expect(row).toBeDefined();
    expect(row).toContain('aria-disabled="true"');
    expect(row).toContain("data-disabled");
    expect(row).toContain("lucide-moon");
    expect(row).toContain("soon");
    expect(row).toContain('role="switch"');
    expect(row).toContain('aria-checked="false"');
    expect(row).toContain('data-state="unchecked"');
    expect(row).toMatch(/<button[^>]*role="switch"[^>]*disabled=""/);
    expect(row).toMatch(/<button[^>]*role="switch"[^>]*tabindex="-1"/);
    const [, darkModeClasses] = classesOf(html, "item");
    expect(darkModeClasses).not.toContain("cursor-pointer");
    expect(darkModeClasses).not.toContain("focus:bg-app-menu-hover");
  });

  test("keeps the full name and email readable instead of cutting them", () => {
    expect(html).toContain("Ada Lovelace");
    expect(html).toContain("ada@example.test");
    expect(html).toContain("break-all");
  });

  test("draws the language submenu in the look of the menu, the current language checked", () => {
    const [subTrigger] = classesOf(html, "sub-trigger");
    expect(subTrigger).toContain("data-[state=open]:bg-app-menu-hover");
    const [subContent] = classesOf(html, "sub-content");
    expect(subContent).toContain("border-app-menu-border");

    expect(html).toContain('data-value="nl" data-state="checked"');
    expect(html).toContain('data-value="en" data-state="unchecked"');
    const current = html.match(/data-value="nl" data-state="checked" class="([^"]*)"/)?.[1];
    expect(current).toContain("data-[state=checked]:bg-app-menu-current");
    expect(current).not.toContain("before:");
    expect(html.match(/lucide-check/g)).toHaveLength(1);
  });
});

describe("ProfileDropdown with a working Dark mode", () => {
  function darkModeRow(isDark: boolean, onChange: (isDark: boolean) => void = () => undefined) {
    selectHandlers = [];
    const html = renderToStaticMarkup(<ProfileDropdown darkMode={{ isDark, onChange }} />);
    const row = html.match(
      /<div data-slot="item"[^>]*>(?:(?!data-slot="item").)*darkMode.*?<\/div>/
    )?.[0];
    return { html, row };
  }

  test("shows a switch the user can use: enabled, no Soon, highlighted like the other rows", () => {
    const { row } = darkModeRow(false);
    expect(row).toBeDefined();
    expect(row).not.toContain("aria-disabled");
    expect(row).not.toContain("soon");
    expect(row).toContain("lucide-moon");
    expect(row).toContain('role="menuitemcheckbox"');
    expect(row).toContain("focus:bg-app-menu-hover");
    expect(row).not.toMatch(/<button[^>]*role="switch"[^>]*disabled=""/);
  });

  test("marks the row and the switch on while dark is in use, off while light is", () => {
    const on = darkModeRow(true).row;
    expect(on).toMatch(/role="menuitemcheckbox" aria-checked="true"/);
    expect(on).toContain('data-state="checked"');
    const off = darkModeRow(false).row;
    expect(off).toMatch(/role="menuitemcheckbox" aria-checked="false"/);
    expect(off).toContain('data-state="unchecked"');
  });

  test("switches to the other theme and keeps the menu open when chosen", () => {
    for (const isDark of [false, true]) {
      const changes: boolean[] = [];
      darkModeRow(isDark, (next) => changes.push(next));
      expect(selectHandlers).toHaveLength(1);
      const event = new Event("select", { cancelable: true });
      selectHandlers[0]?.(event);
      expect(changes).toEqual([!isDark]);
      expect(event.defaultPrevented).toBe(true);
    }
  });
});

describe("ProfileDropdown with organizations", () => {
  const render = (options: OrganizationSwitchOptions = { managedOnly: true }) =>
    renderToStaticMarkup(<ProfileDropdown organizations={options} />);
  const triggerOf = (html: string) =>
    html.match(/<div data-slot="trigger"[^>]*><button.*?<\/button>/)?.[0] ?? "";
  const rows = (html: string) =>
    [...html.matchAll(/data-slot="radio-item"[^>]*data-value="([^"]+)"/g)].map((row) => row[1]);

  test("asks the switch for the organizations the app offers", () => {
    render({ managedOnly: true });
    expect(switchOptions).toEqual({ managedOnly: true });
  });

  test("names the current one in a row below the email, with the others and Create organization in its submenu", () => {
    const html = render();
    expect(rows(html)).toEqual(["org-1", "org-2"]);
    const order = [
      "ada@example.test",
      'aria-label="currentOrganization Meridian Works"',
      'data-slot="sub-content"',
      'data-slot="radio-group" aria-label="yourOrganizations"',
      ">Blue Fen Logistics<",
      ">createOrganization<",
      ">profile<",
    ].map((text) => html.indexOf(text));
    expect(order[0]).toBeGreaterThan(-1);
    expect([...order].sort((a, b) => a - b)).toEqual(order);
  });

  test("marks only the current one, with a check mark and a tint and no line at its edge", () => {
    const html = render();
    expect(html).toContain('data-value="org-1" data-state="checked"');
    expect(html).toContain('data-value="org-2" data-state="unchecked"');
    expect(html.match(/lucide-check/g)).toHaveLength(1);
    const [row] = classesOf(html, "radio-item");
    expect(row).toContain("data-[state=checked]:bg-app-menu-current");
    expect(row).not.toContain("before:");
  });

  test("scrolls a long list inside itself", () => {
    const [group] = classesOf(render(), "radio-group");
    expect(group).toContain("overflow-y-auto");
    expect(group).toContain("max-h-");
  });

  test("switches to the chosen organization and opens the create screen", () => {
    render();
    onRadioChange?.("org-2");
    expect(switchedTo).toEqual(["org-2"]);
    selectHandlers[0]?.(new Event("select"));
    expect(createCalls).toBe(1);
  });

  test("names the user and the current organization in the trigger", () => {
    const trigger = triggerOf(render());
    expect(trigger).toContain('aria-label="accountMenu Ada, Meridian Works"');
    expect(trigger).toContain('title="Meridian Works"');
    expect(trigger).toMatch(/<span class="[^"]*\btruncate\b[^"]*">Meridian Works<\/span>/);
  });

  test("shows a switch under way: the trigger busy, the rows disabled", () => {
    organizationSwitch = { ...organizationSwitch, isBusy: true };
    const html = render();
    expect(triggerOf(html)).toContain('aria-busy="true"');
    expect(triggerOf(html)).toContain("animate-spin");
    expect(html.match(/<div aria-disabled="true" data-slot="radio-item"/g)).toHaveLength(2);
  });

  test("asks for a choice while no organization is chosen, and marks no row", () => {
    organizationSwitch = {
      ...organizationSwitch,
      currentOrganizationId: null,
      currentName: null,
      currentLabel: "selectOrganization",
    };
    const html = render();
    const row = html.match(/<div data-slot="sub-trigger".*?<\/div>/)?.[0];
    expect(row).toContain(">selectOrganization<");
    expect(row).not.toContain("aria-label");
    expect(triggerOf(html)).toContain(">selectOrganization</span>");
    expect(html).not.toContain('data-state="checked"');
    expect(html).not.toContain("lucide-check");
  });

  test("offers Create organization in the menu itself to a user without one", () => {
    organizationSwitch = { ...organizationSwitch, organizations: [], currentOrganizationId: null };
    const html = render();
    expect(html).not.toContain('data-slot="sub"');
    expect(html).toContain(">createOrganization<");
  });

  test("keeps the row for an organization that is not offered, with only Create organization in it", () => {
    organizationSwitch = { ...organizationSwitch, organizations: [] };
    const html = render();
    expect(html).toContain('aria-label="currentOrganization Meridian Works"');
    expect(html).not.toContain('data-slot="radio-group"');
    expect(html).toContain(">createOrganization<");
  });

  test("has no organizations and no name in the trigger when the app hands none", () => {
    const html = renderToStaticMarkup(<ProfileDropdown />);
    expect(html).not.toContain("createOrganization");
    expect(html).not.toContain("Meridian Works");
    expect(triggerOf(html)).not.toContain("aria-label");
  });
});
