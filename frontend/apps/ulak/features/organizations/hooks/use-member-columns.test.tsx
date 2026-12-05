import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import type { ColumnDef } from "@tanstack/react-table";
import type { OrganizationRole } from "@oba/shared/features/organizations/schemas";
import type { OrganizationMemberRow } from "../schemas";

// A static render cannot click. The button is replaced by one that records its
// handler, so a test runs the handler the GitHub login cell registered.
const clicked: (() => void)[] = [];

const actualIntl = { ...(await import("next-intl")) };
const actualButton = { ...(await import("@oba/ui/sky/button")) };

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string, values?: Record<string, string>) =>
    values ? `${key}:${JSON.stringify(values)}` : key,
}));
mock.module("@oba/ui/sky/button", () => ({
  ...actualButton,
  Button: ({ children, onClick }: { children: ReactNode; onClick?: () => void }) => {
    if (onClick) clicked.push(onClick);
    return <span>{children}</span>;
  },
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("@oba/ui/sky/button", () => actualButton);
});

const { useMemberColumns } = await import("./use-member-columns");

function member(overrides: Partial<OrganizationMemberRow>): OrganizationMemberRow {
  return {
    id: "m-ada",
    userId: "u-ada",
    firstName: "Ada",
    lastName: "Lovelace",
    email: "ada@example.com",
    role: "OWNER",
    status: "ACTIVE",
    kind: "HUMAN",
    agentRole: null,
    agentFlow: null,
    agentProvider: null,
    githubLogin: null,
    ...overrides,
  };
}

const opened: OrganizationMemberRow[] = [];

interface Viewer {
  currentUserRole?: OrganizationRole;
  editingUserId?: string | null;
}

function columns(
  canEdit: boolean,
  { currentUserRole = "ADMIN", editingUserId = null }: Viewer = {}
): ColumnDef<OrganizationMemberRow, unknown>[] {
  let result: ColumnDef<OrganizationMemberRow, unknown>[] | undefined;
  function Probe() {
    result = useMemberColumns({
      canEdit,
      currentUserId: "u-ada",
      currentUserRole,
      editingUserId,
      onEdit: () => undefined,
      onRoleChange: () => undefined,
      onStatusChange: () => undefined,
      onRemove: () => undefined,
      onEditGithubLogin: (row) => void opened.push(row),
      isUpdating: false,
      isRemoving: false,
    });
    return null;
  }
  renderToStaticMarkup(<Probe />);
  return result!;
}

function renderCell(columnId: string, row: OrganizationMemberRow, viewer: Viewer = {}): string {
  const column = columns(true, viewer).find((candidate) => candidate.id === columnId)!;
  const Cell = column.cell as (context: { row: { original: OrganizationMemberRow } }) => ReactNode;
  return renderToStaticMarkup(<>{Cell({ row: { original: row } })}</>);
}

function renderLogin(row: OrganizationMemberRow): string {
  return renderCell("githubLogin", row);
}

beforeEach(() => {
  clicked.length = 0;
  opened.length = 0;
});

describe("useMemberColumns GitHub login", () => {
  test("an OWNER or ADMIN sees the GitHub login column, a MEMBER does not", () => {
    expect(columns(true).map((column) => column.id)).toEqual([
      "userId",
      "email",
      "githubLogin",
      "role",
      "status",
      "actions",
    ]);
    expect(columns(false).map((column) => column.id)).not.toContain("githubLogin");
  });

  test("shows the login, or that none is set", () => {
    expect(renderLogin(member({ githubLogin: "octocat" }))).toContain("octocat");
    expect(renderLogin(member({}))).toContain("members.githubLoginNotSet");
  });

  test("the edit button opens the dialog for the person, also for the viewer's own row and an OWNER", () => {
    const own = member({});
    const html = renderLogin(own);

    clicked.at(-1)!();

    expect(html).toContain("members.githubLoginEdit:{&quot;name&quot;:&quot;Ada Lovelace&quot;}");
    expect(opened).toEqual([own]);
  });

  test("an agent gets no login and no edit button", () => {
    const html = renderLogin(member({ kind: "AGENT", agentRole: "CYBERSECURITY_ENGINEER" }));

    expect(html).toBe("");
    expect(clicked).toEqual([]);
  });
});

describe("useMemberColumns markup in member data", () => {
  test("a name and a login holding markup are shown as text, never as elements", () => {
    const row = member({
      firstName: '<img src=x onerror="alert(1)">',
      lastName: "<b>Lovelace</b>",
      githubLogin: "<script>alert(1)</script>",
    });

    const name = renderCell("userId", row);
    const login = renderLogin(row);

    expect(name).toContain(
      "&lt;img src=x onerror=&quot;alert(1)&quot;&gt; &lt;b&gt;Lovelace&lt;/b&gt;"
    );
    expect(login).toContain("&lt;script&gt;alert(1)&lt;/script&gt;");
    for (const html of [name, login]) {
      expect(html).not.toContain("<img");
      expect(html).not.toContain("<b>");
      expect(html).not.toContain("<script");
    }
  });
});

describe("useMemberColumns role picker", () => {
  // The picker shows as a combobox; a row the viewer cannot change keeps its badge.
  const picker = 'role="combobox"';
  const grace = (role: OrganizationRole) =>
    member({ id: "m-grace", userId: "u-grace", email: "grace@example.com", role });

  test("an OWNER editing another OWNER gets the picker, so one owner demotes another", () => {
    expect(renderCell("role", grace("OWNER"), { currentUserRole: "OWNER", editingUserId: "u-grace" }))
      .toContain(picker);
  });

  test("an OWNER editing an ADMIN gets the picker", () => {
    expect(renderCell("role", grace("ADMIN"), { currentUserRole: "OWNER", editingUserId: "u-grace" }))
      .toContain(picker);
  });

  test("an ADMIN editing an ADMIN gets the picker", () => {
    expect(renderCell("role", grace("ADMIN"), { currentUserRole: "ADMIN", editingUserId: "u-grace" }))
      .toContain(picker);
  });

  test("an ADMIN never gets a picker on an OWNER row", () => {
    expect(renderCell("role", grace("OWNER"), { currentUserRole: "ADMIN", editingUserId: "u-grace" }))
      .not.toContain(picker);
  });

  test("a row that is not being edited shows the badge", () => {
    expect(renderCell("role", grace("ADMIN"), { currentUserRole: "OWNER", editingUserId: null }))
      .not.toContain(picker);
  });
});
