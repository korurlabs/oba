import type { Metadata, Viewport } from "next";
import { Alexandria, JetBrains_Mono } from "next/font/google";
import { connection } from "next/server";
import { getTranslations } from "next-intl/server";
import type { ReactNode } from "react";

import { readRuntimeConfig } from "@oba/shared/lib/runtime-config";

import "./globals.css";
import { Providers } from "./providers";

const alexandria = Alexandria({
  subsets: ["latin", "latin-ext"],
  weight: ["300", "400", "500", "600", "700", "800"],
  variable: "--font-alexandria",
  display: "swap",
});

/** The section names of the menu. */
const jetBrainsMono = JetBrains_Mono({
  subsets: ["latin", "latin-ext"],
  weight: ["400"],
  variable: "--font-jetbrains-mono",
  display: "swap",
});

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages");
  return {
    title: {
      default: "Agents",
      template: "%s · Agents",
    },
    description: t("description"),
    robots: {
      index: false,
      follow: false,
    },
  };
}

export const viewport: Viewport = {
  themeColor: "#f8fbff",
};

export default async function RootLayout({ children }: Readonly<{ children: ReactNode }>) {
  // The public URLs belong to the deployment, not the build: waiting for the
  // request keeps Next.js from prerendering them into a page at build time.
  await connection();
  const runtimeConfig = readRuntimeConfig();

  return (
    // The theme provider sets the theme class on <html> before React hydrates.
    <html lang="en" data-scroll-behavior="smooth" suppressHydrationWarning>
      <body className={`${alexandria.variable} ${jetBrainsMono.variable} font-sans antialiased`}>
        <Providers runtimeConfig={runtimeConfig}>{children}</Providers>
      </body>
    </html>
  );
}
