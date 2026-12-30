import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";

// The popover mounts its content only while open, so it is replaced by a
// passthrough and the test sees the list of apps the switcher builds.
// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualPopover = { ...(await import("@oba/ui/components/popover")) };
const actualIntl = { ...(await import("next-intl")) };
const actualGetMe = { ...(await import("../../features/users/hooks/use-get-me")) };

mock.module("@oba/ui/components/popover", () => ({
  ...actualPopover,
  Popover: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
  PopoverTrigger: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
  PopoverContent: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
}));
mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
// What the current-user query answers; each test sets it. By default the user
// manages an organization that grants every app, so every app is listed.
type Membership = {
  id: string;
  name: string;
  role: string;
  organizationStatus: string;
  apps?: string[];
};
const MANAGER: Membership[] = [
  {
    id: "org-1",
    name: "Korur",
    role: "OWNER",
    organizationStatus: "ACTIVE",
    apps: ["KAZAN", "SKILLS", "KALKAN", "OTAK", "DRIVE", "CHAT", "MAIL"],
  },
];
let meResult: { data?: { success: boolean; data?: { organizations: Membership[] } } };

mock.module("../../features/users/hooks/use-get-me", () => ({
  ...actualGetMe,
  useGetMe: () => meResult,
}));

afterAll(() => {
  mock.module("@oba/ui/components/popover", () => actualPopover);
  mock.module("next-intl", () => actualIntl);
  mock.module("../../features/users/hooks/use-get-me", () => actualGetMe);
});

const { AppSwitcher } = await import("./app-switcher");
const { menuApps } = await import("../../constants/apps");
const { RuntimeConfigProvider } = await import("../../providers/RuntimeConfigProvider");

// Origins of a deployment other than Korur's, so a link proves it came from the
// run-time config and not from a default.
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
const OBA_APPS = menuApps(CONFIG);

function renderSwitcher(switcher: React.ReactElement): string {
  return renderToStaticMarkup(
    <RuntimeConfigProvider config={CONFIG}>{switcher}</RuntimeConfigProvider>
  );
}

beforeEach(() => {
  meResult = { data: { success: true, data: { organizations: MANAGER } } };
});

describe("AppSwitcher", () => {
  test("links every app except the current one", () => {
    const html = renderSwitcher(<AppSwitcher currentAppId="ulak" />);

    for (const app of OBA_APPS) {
      const link = `href="${app.url}"`;
      if (app.id === "ulak") expect(html).not.toContain(link);
      else expect(html).toContain(link);
    }
  });

  test("marks the current app as the current page and names every app, without a description", () => {
    const html = renderSwitcher(<AppSwitcher currentAppId="skills" />);

    expect(html.match(/aria-current="page"/g)).toHaveLength(1);
    for (const app of OBA_APPS) expect(html).toContain(`${app.id}.name`);
    expect(html).not.toContain(".description");
  });

  test("lists the nine apps in menu order", () => {
    const html = renderSwitcher(<AppSwitcher currentAppId="kazan" />);
    const names = [...html.matchAll(/([a-z]+)\.name/g)].map((match) => match[1]);

    expect(names).toEqual([
      "ulak",
      "kazan",
      "skills",
      "kalkan",
      "otak",
      "chat",
      "mail",
      "drive",
      "vault",
    ]);
  });

  test("opens the Chat app and the configured Vault", () => {
    const html = renderSwitcher(<AppSwitcher currentAppId="ulak" />);

    expect(html).toContain('href="https://chat.example.test"');
    expect(html).toContain('href="https://vault.example.test"');
  });

  test("tints the current tile and tells a screen reader it is current, without a line at its side", () => {
    const html = renderSwitcher(<AppSwitcher currentAppId="skills" />);
    const current = html.match(/<div aria-current="page" class="([^"]*)"/)?.[1] ?? "";

    expect(current).toContain("bg-app-menu-current");
    expect(current).toContain("rounded-lg");
    expect(current).not.toMatch(/border|before:/);
    expect(html.match(/>current</g)).toHaveLength(1);
    expect(html).toMatch(/skills\.name<\/span><span class="sr-only">current</);
  });

  test("shows a visible outline on a focused link", () => {
    const html = renderSwitcher(<AppSwitcher currentAppId="skills" />);
    const links = [...html.matchAll(/<a href="[^"]*" class="([^"]*)"/g)].map((m) => m[1] ?? "");

    expect(links).toHaveLength(8);
    for (const link of links) {
      expect(link).toContain("focus-visible:outline-2");
      // The sky theme sets the outline style of every focused element to none.
      expect(link).toContain("focus-visible:outline-solid");
    }
  });

  test("heads the grid with the title that labels it", () => {
    const html = renderSwitcher(<AppSwitcher currentAppId="skills" />);
    const id = html.match(/<h2 id="([^"]+)" [^>]*>yourApps<\/h2>/)?.[1];

    expect(id).toBeDefined();
    expect(html).toContain(`role="group" aria-labelledby="${id}"`);
  });

  test("never lists Account, and marks no tile current inside Account", () => {
    const html = renderSwitcher(<AppSwitcher currentAppId="account" />);

    expect(html).not.toContain("account.name");
    expect(html).not.toContain(`href="${CONFIG.appUrls.account}"`);
    expect(html).not.toContain('aria-current="page"');
    expect(html).toContain("kazan.name");
  });

  test("shows one mark per tile, at the size of its drawing", () => {
    const html = renderSwitcher(<AppSwitcher currentAppId="skills" />);
    const marks = html.match(
      /<svg [^>]*viewBox="0 0 24 24" width="24" height="24" fill="currentColor"/g
    );

    expect(marks).toHaveLength(OBA_APPS.length);
  });

  test("offers the switch label on the trigger", () => {
    const html = renderSwitcher(<AppSwitcher currentAppId="kazan" />);

    expect(html).toContain('aria-label="switchApp"');
  });
});

describe("AppSwitcher ulak entry", () => {
  const ulakLink = `href="${OBA_APPS.find((app) => app.id === "ulak")?.url}"`;

  test("lists ulak for a user who manages an organization", () => {
    expect(renderSwitcher(<AppSwitcher currentAppId="kazan" />)).toContain(ulakLink);
  });

  test("lists ulak as the current app even for a member-only user", () => {
    meResult = {
      data: {
        success: true,
        data: {
          organizations: [
            {
              id: "o",
              name: "Joined",
              role: "MEMBER",
              organizationStatus: "ACTIVE",
              apps: ["KAZAN", "SKILLS"],
            },
          ],
        },
      },
    };

    const html = renderSwitcher(<AppSwitcher currentAppId="ulak" />);

    expect(html).toContain("ulak.name");
    expect(html.match(/aria-current="page"/g)).toHaveLength(1);
  });

  test("hides ulak from a member-only user", () => {
    meResult = {
      data: {
        success: true,
        data: {
          organizations: [
            {
              id: "o",
              name: "Joined",
              role: "MEMBER",
              organizationStatus: "ACTIVE",
              apps: ["KAZAN", "SKILLS"],
            },
          ],
        },
      },
    };

    const html = renderSwitcher(<AppSwitcher currentAppId="kazan" />);

    expect(html).not.toContain("ulak.name");
    expect(html).not.toContain(ulakLink);
    expect(html).toContain("skills.name");
  });

  test("hides ulak from a user whose only owned organization is DISABLED", () => {
    meResult = {
      data: {
        success: true,
        data: {
          organizations: [
            { id: "o", name: "Closed", role: "OWNER", organizationStatus: "DISABLED" },
          ],
        },
      },
    };

    expect(renderSwitcher(<AppSwitcher currentAppId="kazan" />)).not.toContain("ulak.name");
  });

  test("hides ulak while the current user is unknown", () => {
    meResult = {};

    expect(renderSwitcher(<AppSwitcher currentAppId="kazan" />)).not.toContain("ulak.name");
  });
});

describe("AppSwitcher app access", () => {
  const kazanLink = `href="${OBA_APPS.find((app) => app.id === "kazan")?.url}"`;
  const skillsLink = `href="${OBA_APPS.find((app) => app.id === "skills")?.url}"`;
  const kalkanLink = `href="${OBA_APPS.find((app) => app.id === "kalkan")?.url}"`;
  const otakLink = `href="${OBA_APPS.find((app) => app.id === "otak")?.url}"`;
  const withOrganizations = (organizations: Membership[]): typeof meResult => ({
    data: { success: true, data: { organizations } },
  });
  const member = (apps?: string[], organizationStatus = "ACTIVE"): Membership => ({
    id: "o",
    name: "Joined",
    role: "MEMBER",
    organizationStatus,
    apps,
  });

  test("hides kazan from a user whose organizations do not grant KAZAN", () => {
    meResult = withOrganizations([member(["SKILLS"])]);

    const html = renderSwitcher(<AppSwitcher currentAppId="account" />);

    expect(html).not.toContain(kazanLink);
    expect(html).toContain(skillsLink);
  });

  test("hides kazan and skills when the API sends no apps", () => {
    meResult = withOrganizations([member()]);

    const html = renderSwitcher(<AppSwitcher currentAppId="account" />);

    expect(html).not.toContain(kazanLink);
    expect(html).not.toContain(skillsLink);
  });

  test("hides kalkan and otak from a user whose organizations do not grant them", () => {
    meResult = withOrganizations([member(["KAZAN", "SKILLS"])]);

    const html = renderSwitcher(<AppSwitcher currentAppId="account" />);

    expect(html).not.toContain(kalkanLink);
    expect(html).not.toContain(otakLink);
    expect(html).toContain(kazanLink);
  });

  test("lists kalkan and otak for a user whose organization grants them", () => {
    meResult = withOrganizations([member(["KALKAN", "OTAK"])]);

    const html = renderSwitcher(<AppSwitcher currentAppId="account" />);

    expect(html).toContain(kalkanLink);
    expect(html).toContain(otakLink);
    expect(html).not.toContain(kazanLink);
  });

  test("hides kalkan and otak when the API sends no apps", () => {
    meResult = withOrganizations([member()]);

    const html = renderSwitcher(<AppSwitcher currentAppId="account" />);

    expect(html).not.toContain(kalkanLink);
    expect(html).not.toContain(otakLink);
  });

  test("hides an app that only a DISABLED organization grants", () => {
    meResult = withOrganizations([member(["KAZAN"], "DISABLED")]);

    expect(renderSwitcher(<AppSwitcher currentAppId="account" />)).not.toContain(kazanLink);
  });

  test("keeps the granted apps while the current user loads, and still hides ulak", () => {
    meResult = {};

    const html = renderSwitcher(<AppSwitcher currentAppId="account" />);

    expect(html).toContain(kazanLink);
    expect(html).toContain(skillsLink);
    expect(html).toContain(kalkanLink);
    expect(html).toContain(otakLink);
    expect(html).not.toContain("ulak.name");
  });

  test("lists the current app even when no organization grants it", () => {
    meResult = withOrganizations([member()]);

    const html = renderSwitcher(<AppSwitcher currentAppId="kazan" />);

    expect(html).toContain("kazan.name");
    expect(html.match(/aria-current="page"/g)).toHaveLength(1);
  });

  test("lists chat only when an active organization grants it", () => {
    const chat = (organizations: Membership[]): boolean => {
      meResult = withOrganizations(organizations);
      return renderSwitcher(<AppSwitcher currentAppId="account" />).includes("chat.name");
    };

    expect(chat([member(["CHAT"])])).toBe(true);
    expect(chat([member(["KAZAN"])])).toBe(false);
    expect(chat([member(["CHAT"], "DISABLED")])).toBe(false);
  });

  test("lists mail only when an active organization grants it", () => {
    const mail = (organizations: Membership[]): boolean => {
      meResult = withOrganizations(organizations);
      return renderSwitcher(<AppSwitcher currentAppId="account" />).includes("mail.name");
    };

    expect(mail([member(["MAIL"])])).toBe(true);
    expect(mail([member(["KAZAN"])])).toBe(false);
    expect(mail([member(["MAIL"], "DISABLED")])).toBe(false);
  });

  test("leaves mail out where the deployment does not serve it, even with a grant", () => {
    meResult = withOrganizations([member(["MAIL"])]);
    const html = renderToStaticMarkup(
      <RuntimeConfigProvider config={{ ...CONFIG, mailEnabled: false }}>
        <AppSwitcher currentAppId="account" />
      </RuntimeConfigProvider>
    );
    expect(html).not.toContain("mail.name");
    expect(html).toContain("vault.name");
  });

  test("lists vault for everyone, even without an organization", () => {
    meResult = withOrganizations([]);
    const html = renderSwitcher(<AppSwitcher currentAppId="account" />);
    expect(html).not.toContain("mail.name");
    expect(html).toContain("vault.name");
  });

  test("never lists ulak for a user who only holds app grants", () => {
    meResult = withOrganizations([member(["KAZAN", "SKILLS"])]);

    expect(renderSwitcher(<AppSwitcher currentAppId="kazan" />)).not.toContain("ulak.name");
  });
});
