import { afterEach, describe, expect, test } from "bun:test";
import type { MouseEvent, ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";

import {
  handleNavClick,
  SkyAppShell,
  SkySidebar,
  SkyTopBar,
  type SkyLinkProps,
  type SkyNavItem,
} from "./app-shell";
import { SidebarProvider } from "./sidebar";
import { Seed } from "./sidebar-width-support";

function Link({ href, children, ...rest }: SkyLinkProps) {
  return (
    <a href={href} {...rest}>
      {children}
    </a>
  );
}

const Icon = () => <svg />;

function item(label: string, href: string): SkyNavItem {
  return { label, href, icon: Icon };
}

function markup(props: Partial<Parameters<typeof SkySidebar>[0]>, children?: ReactNode): string {
  return renderToStaticMarkup(
    <SidebarProvider>
      <SkySidebar pathname="/" linkComponent={Link} {...props}>
        {children}
      </SkySidebar>
    </SidebarProvider>
  );
}

describe("SkySidebar", () => {
  test("renders its children after the sections, inside the scrolling content", () => {
    const html = markup(
      { sections: [{ label: "Pages", items: [item("Overview", "/overview")] }] },
      <nav data-tree="">The tree</nav>
    );
    expect(html).toContain("Overview");
    expect(html).toContain('data-tree=""');
    expect(html.indexOf("Overview")).toBeLessThan(html.indexOf('data-tree=""'));
    const content = html.indexOf('data-sidebar="content"');
    expect(content).toBeGreaterThan(-1);
    expect(content).toBeLessThan(html.indexOf('data-tree=""'));
  });

  test("renders children alone when the app passes no sections", () => {
    const html = markup({}, <nav data-tree="">The tree</nav>);
    expect(html).toContain("The tree");
    expect(html).not.toContain('data-sidebar="group-label"');
  });

  test("renders every footer entry, in order, below the content", () => {
    const html = markup({
      footerItems: [
        item("Recent", "/recent"),
        item("Trash", "/trash"),
        item("Settings", "/settings"),
      ],
    });
    const footer = html.slice(html.indexOf('data-sidebar="footer"'));
    for (const label of ["Recent", "Trash", "Settings"]) expect(footer).toContain(label);
    expect(footer.indexOf("Recent")).toBeLessThan(footer.indexOf("Trash"));
    expect(footer.indexOf("Trash")).toBeLessThan(footer.indexOf("Settings"));
    expect(footer).toContain('href="/recent"');
    expect(footer).toContain('href="/settings"');
  });

  test("marks the footer entry whose page is in view", () => {
    const html = markup({
      pathname: "/trash",
      footerItems: [item("Recent", "/recent"), item("Trash", "/trash")],
    });
    expect(html.match(/data-active="true"/g)).toHaveLength(1);
    expect(html.indexOf('data-active="true"')).toBeGreaterThan(html.indexOf('href="/recent"'));
  });

  test("keeps the button that collapses the menu below the footer entries, named by what it does", () => {
    const html = markup({ footerItems: [item("Settings", "/settings")] });
    const footer = html.slice(html.indexOf('data-sidebar="footer"'));
    expect(footer).toContain('aria-label="Collapse menu"');
    expect(footer.indexOf('aria-label="Collapse menu"')).toBeGreaterThan(
      footer.indexOf('href="/settings"')
    );
    expect(markup({})).toContain('aria-label="Collapse menu"');
  });

  test("attaches the menu to the window instead of floating it", () => {
    const html = markup({});
    expect(html).toContain('data-variant="sidebar"');
    expect(html).not.toContain('data-variant="floating"');
  });

  test("draws a floating menu without the collapse button, and without a foot when it has no entries", () => {
    const html = markup({ variant: "floating" });
    expect(html).toContain('data-variant="floating"');
    expect(html).not.toContain('aria-label="Collapse menu"');
    expect(html).not.toContain('data-sidebar="footer"');
  });

  test("renders without sections, children or footer entries", () => {
    const html = markup({});
    expect(html).toContain('data-sidebar="content"');
  });

  test("draws the rail at the panel's edge by default", () => {
    const html = markup({});
    expect(html).toContain('data-sidebar="rail"');
  });

  test("draws the given edge in place of the rail", () => {
    const html = markup({ edge: <span data-edge="" /> });
    expect(html).toContain('data-edge=""');
    expect(html).not.toContain('data-sidebar="rail"');
  });
});

function topBarToggle(): string {
  const html = renderToStaticMarkup(
    <SidebarProvider>
      <SkyTopBar logo="Logo" homeLabel="Home" linkComponent={Link} />
    </SidebarProvider>
  );
  const trigger = html.match(/<button[^>]*data-sidebar="trigger"[^>]*>/);
  expect(trigger).not.toBeNull();
  return trigger?.[0] ?? "";
}

describe("SkyTopBar", () => {
  test("shows the menu toggle only below 768px, where the menu is a sheet, whatever the app's md breakpoint", () => {
    const toggle = topBarToggle();
    expect(toggle).toContain("min-[768px]:hidden");
    expect(toggle).not.toMatch(/[" ]md:hidden/);
  });
});

function shell(props: Partial<Parameters<typeof SkyAppShell>[0]>): string {
  return renderToStaticMarkup(
    <SkyAppShell
      logo="Logo"
      homeLabel="Home"
      pathname="/"
      linkComponent={Link}
      menuWidthKey="test-sidebar-width"
      {...props}
    >
      <p data-page="">The page</p>
    </SkyAppShell>
  );
}

describe("SkyAppShell", () => {
  test("puts the page in a centred column by default", () => {
    const html = shell({});
    expect(html).toContain("max-w-7xl");
    expect(html).toContain("overflow-auto");
    expect(html).toContain('data-page=""');
  });

  test("lets the page fill the space beside the menu with fill", () => {
    const html = shell({ fill: true });
    expect(html).not.toContain("max-w-7xl");
    expect(html).toMatch(/<main class="[^"]*flex-col[^"]*overflow-hidden[^"]*"><p data-page="">/);
  });

  test("gives the menu the width variable, 248 before a stored width is read", () => {
    const wrapper = shell({}).match(/<div[^>]*data-slot="sidebar-wrapper"[^>]*>/)?.[0] ?? "";
    expect(wrapper).toContain("--sidebar-width:248px");
    // No width animation until the stored width has been painted once.
    expect(wrapper).toContain("[data-slot=sidebar-container]]:transition-none");
  });

  test("draws the first frame as the viewer left the menu", () => {
    const html = shell({ menuState: { open: false, width: 320 } });
    expect(html).toContain("--sidebar-width:320px");
    expect(html).toContain('data-state="collapsed"');
    expect(html).toContain('aria-label="Expand menu"');
    expect(shell({})).toContain('data-state="expanded"');
  });

  test("gives a floating menu its own width", () => {
    const html = shell({ variant: "floating" });
    expect(html).toContain("--sidebar-width:236px");
    expect(html).toContain('aria-valuemin="206"');
    expect(shell({ variant: "floating", menuDefaultWidth: 300 })).toContain(
      "--sidebar-width:300px"
    );
  });

  test("holds a width the viewer chose at the limit of the variant", () => {
    const menuState = { open: true, width: 100 };
    expect(shell({ variant: "sidebar", menuState })).toContain("--sidebar-width:224px");
    expect(shell({ variant: "floating", menuState })).toContain("--sidebar-width:206px");
  });

  test("draws the resize edge in place of the rail by default", () => {
    const html = shell({});
    const edge = html.match(/<div[^>]*role="separator"[^>]*>/)?.[0] ?? "";
    expect(edge).toContain('aria-label="Resize the menu"');
    expect(edge).toContain('aria-valuenow="248"');
    expect(html).not.toContain('<button data-sidebar="rail"');
  });

  test("passes the edge through", () => {
    const html = shell({ edge: <span data-edge="" /> });
    expect(html).toContain('data-edge=""');
    expect(html).not.toContain('data-sidebar="rail"');
  });
});

/** Puts what the browser remembers on the document ahead of the shell's effects. */
function Cookie({ value }: { value: string }) {
  if (document.cookie === undefined) document.cookie = value;
  return null;
}

async function liveShell(cookie: string, props: Partial<Parameters<typeof SkyAppShell>[0]> = {}) {
  const screen = await renderLive(
    <>
      <Seed />
      <Cookie value={cookie} />
      <SkyAppShell
        logo="Logo"
        homeLabel="Home"
        pathname="/"
        linkComponent={Link}
        menuWidthKey="test-sidebar-width"
        {...props}
      >
        <p>The page</p>
      </SkyAppShell>
    </>
  );
  await screen.settle();
  return screen;
}

const YEAR = "path=/; max-age=31536000; samesite=lax";

describe("the button that collapses the menu", () => {
  afterEach(cleanup);

  test("shrinks and widens the menu, and remembers both for a year", async () => {
    const screen = await liveShell("");
    await screen.byAttribute("aria-label", "Collapse menu")[0]?.click();
    expect(screen.byAttribute("data-slot", "sidebar")[0]?.attribute("data-state")).toBe(
      "collapsed"
    );
    expect(document.cookie).toBe(`sidebar_state=false; ${YEAR}`);
    await screen.byAttribute("aria-label", "Expand menu")[0]?.click();
    expect(screen.byAttribute("data-slot", "sidebar")[0]?.attribute("data-state")).toBe("expanded");
    expect(document.cookie).toBe(`sidebar_state=true; ${YEAR}`);
  });

  test("a visit keeps a collapsed menu for another year", async () => {
    await liveShell("other=1; sidebar_state=false", { menuState: { open: false, width: null } });
    expect(document.cookie).toBe(`sidebar_state=false; ${YEAR}`);
  });

  test("a visit writes nothing for a viewer who never collapsed the menu", async () => {
    await liveShell("other=1");
    expect(document.cookie).toBe("other=1");
  });
});

function click(prevent: boolean): { closed: boolean; handled: boolean } {
  const state = { closed: false, handled: false, prevented: false };
  const event = {
    preventDefault: () => {
      state.prevented = true;
    },
    get defaultPrevented() {
      return state.prevented;
    },
  } as unknown as MouseEvent<HTMLAnchorElement>;
  handleNavClick(
    event,
    (clicked: MouseEvent<HTMLAnchorElement>) => {
      state.handled = true;
      if (prevent) clicked.preventDefault();
    },
    () => {
      state.closed = true;
    }
  );
  return { closed: state.closed, handled: state.handled };
}

describe("handleNavClick", () => {
  test("runs the app's handler and closes the menu sheet", () => {
    expect(click(false)).toEqual({ closed: true, handled: true });
  });

  test("keeps the sheet open when the app's handler keeps the page", () => {
    expect(click(true)).toEqual({ closed: false, handled: true });
  });

  test("closes the sheet when the app passes no handler", () => {
    let closed = false;
    handleNavClick({ defaultPrevented: false } as MouseEvent<HTMLAnchorElement>, undefined, () => {
      closed = true;
    });
    expect(closed).toBe(true);
  });
});
