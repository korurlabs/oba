import { cookies } from "next/headers";
import { Suspense, type ReactNode } from "react";

import { readSkyMenuState } from "@oba/ui/sky/menu-state";

import { AppShell, IdentityGate } from "@/components/layout";
import { LiveUpdates } from "@/features/sessions/components";

/**
 * Every page of Skills sits behind the identity gate: it signs the visitor in
 * and resolves the organization before the shell and the page render. The
 * live stream is opened once here, so it survives moving between pages.
 */
export default async function DashboardLayout({ children }: Readonly<{ children: ReactNode }>) {
  const menuState = readSkyMenuState(await cookies());
  return (
    <Suspense>
      <IdentityGate>
        <AppShell menuState={menuState}>
          <LiveUpdates />
          {children}
        </AppShell>
      </IdentityGate>
    </Suspense>
  );
}
