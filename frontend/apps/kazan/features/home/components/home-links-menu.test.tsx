import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import shared from "@oba/shared/locales/en.json";

// The menu mounts its content only while open, so it is replaced by a
// passthrough. Copies, not the namespaces: mock.module rewrites a loaded module
// in place, so the afterAll restore would otherwise put the mocks back.
const actualMenu = { ...(await import("@oba/ui/sky/dropdown-menu")) };
const actualIntl = { ...(await import("next-intl")) };
const actualGetMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualSummary = { ...(await import("../hooks/use-home-summary")) };

type Children = { children: React.ReactNode };
const Passthrough = ({ children }: Children) => <div>{children}</div>;
const appNames: Record<string, unknown> = shared.apps;

mock.module("@oba/ui/sky/dropdown-menu", () => ({
  ...actualMenu,
  DropdownMenu: Passthrough,
  DropdownMenuContent: Passthrough,
  DropdownMenuGroup: Passthrough,
  DropdownMenuItem: Passthrough,
  DropdownMenuLabel: Passthrough,
  DropdownMenuSeparator: () => null,
  DropdownMenuTrigger: Passthrough,
}));
mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: (namespace: string) => (key: string) => {
    if (namespace !== "apps") return key;
    return (appNames[key.replace(".name", "")] as { name: string }).name;
  },
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ href, children }: Children & { href: string }) => <a href={href}>{children}</a>,
}));
mock.module("../hooks/use-home-summary", () => ({
  ...actualSummary,
  useHomeSummary: () => ({ data: undefined, isPending: true, isError: false }),
}));
let organizations: object[];
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualGetMe,
  useGetMe: () => ({ data: { success: true, data: { organizations } } }),
}));

afterAll(() => {
  mock.module("@oba/ui/sky/dropdown-menu", () => actualMenu);
  mock.module("next-intl", () => actualIntl);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualGetMe);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("../hooks/use-home-summary", () => actualSummary);
});

const { HomeLinksMenu } = await import("./home-links-menu");
const { RuntimeConfigProvider } = await import("@oba/shared/providers/RuntimeConfigProvider");

const CONFIG = {
  apiBaseUrl: "https://api.example.test",
  baseUrl: "https://kazan.example.test",
  appUrls: {
    kazan: "https://kazan.example.test",
    skills: "https://skills.example.test",
    kalkan: "https://kalkan.example.test",
    otak: "https://otak.example.test",
    drive: "https://drive.example.test",
    chat: "https://chat.example.test",
    mail: "https://mail.example.test",
    ulak: "https://ulak.example.test",
    account: "https://account.example.test",
  },
  vaultUrl: "https://vault.example.test",
  mailEnabled: true,
};

/** The address and text of every link in the menu, in the order shown. */
function links(config: typeof CONFIG = CONFIG): [string, string][] {
  const html = renderToStaticMarkup(
    <RuntimeConfigProvider config={config}>
      <HomeLinksMenu />
    </RuntimeConfigProvider>
  );
  return [...html.matchAll(/<a href="([^"]+)"[^>]*>(.*?)<\/a>/g)].map((match) => [
    match[1] ?? "",
    /<span>([^<]*)<\/span>/.exec(match[2] ?? "")?.[1] ?? "",
  ]);
}

const organization = (role: string, apps: string[]) => ({
  id: "org-1",
  name: "Example",
  role,
  organizationStatus: "ACTIVE",
  apps,
});

beforeEach(() => {
  organizations = [
    organization("OWNER", ["KAZAN", "SKILLS", "KALKAN", "OTAK", "DRIVE", "CHAT", "MAIL"]),
  ];
});

describe("HomeLinksMenu", () => {
  test("lists the other apps of the app menu, with this deployment's addresses", () => {
    expect(links().slice(2)).toEqual([
      ["https://ulak.example.test", "Admin"],
      ["https://skills.example.test", "Skills"],
      ["https://kalkan.example.test", "Pages"],
      ["https://otak.example.test", "Relations"],
      ["https://chat.example.test", "Chat"],
      ["https://mail.example.test", "Mail"],
      ["https://drive.example.test", "Drive"],
      ["https://vault.example.test", "Vault"],
      ["https://betiks.korur.com", "apps.betiks.name"],
    ]);
  });

  test("leaves out the apps the user cannot open", () => {
    organizations = [organization("MEMBER", ["KAZAN", "MAIL"])];

    expect(links().map(([, name]) => name)).toEqual([
      "links.openIncidents",
      "links.openSprintTickets",
      "Mail",
      "Vault",
      "apps.betiks.name",
    ]);
  });

  test("leaves out Mail where the deployment does not serve it", () => {
    organizations = [organization("MEMBER", ["KAZAN", "MAIL"])];

    expect(links({ ...CONFIG, mailEnabled: false }).map(([, name]) => name)).toEqual([
      "links.openIncidents",
      "links.openSprintTickets",
      "Vault",
      "apps.betiks.name",
    ]);
  });
});
