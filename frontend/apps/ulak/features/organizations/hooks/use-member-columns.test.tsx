import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import type { ColumnDef } from "@tanstack/react-table";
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

function columns(canEdit: boolean): ColumnDef<OrganizationMemberRow, unknown>[] {
  let result: ColumnDef<OrganizationMemberRow, unknown>[] | undefined;
  function Probe() {
    result = useMemberColumns({
      canEdit,
      currentUserId: "u-ada",
      currentUserRole: "ADMIN",
      editingUserId: null,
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

function renderLogin(row: OrganizationMemberRow): string {
  const column = columns(true).find((candidate) => candidate.id === "githubLogin")!;
  const Cell = column.cell as (context: { row: { original: OrganizationMemberRow } }) => ReactNode;
  return renderToStaticMarkup(<>{Cell({ row: { original: row } })}</>);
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
