import {
  NextIntlClientProvider,
  OrganizationSyncProvider,
  QueryClientProvider,
  QueryParamsProvider,
  RuntimeConfigProvider,
  SessionProvider,
  ThemeProvider,
} from "@oba/shared/providers";
import { Toaster } from "@oba/ui/components/sonner";
import React from "react";
import { Locale } from "@oba/shared/types";
import type { RuntimeConfig } from "@oba/shared/lib/runtime-config";

export function Providers({
  children,
  locale,
  runtimeConfig,
  nonce,
}: {
  children: React.ReactNode;
  locale: Locale;
  runtimeConfig: RuntimeConfig;
  /** Lets the theme's inline script run under the content security policy. */
  nonce?: string;
}) {
  return (
    <RuntimeConfigProvider config={runtimeConfig}>
      <NextIntlClientProvider locale={locale}>
        <QueryParamsProvider>
          {/* The theme follows the user's Oba-wide preference, light, dark or the system's. */}
          <ThemeProvider nonce={nonce}>
            <SessionProvider>
              <QueryClientProvider>
                <OrganizationSyncProvider>
                  {children}
                  {/* At the bottom, where the others are, it would lie over Send and Save. */}
                  <Toaster closeButton position="top-center" />
                </OrganizationSyncProvider>
              </QueryClientProvider>
            </SessionProvider>
          </ThemeProvider>
        </QueryParamsProvider>
      </NextIntlClientProvider>
    </RuntimeConfigProvider>
  );
}
