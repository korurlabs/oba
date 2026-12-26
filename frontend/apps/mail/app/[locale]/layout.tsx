import type { Metadata } from "next";
import { Alexandria, Inter, JetBrains_Mono } from "next/font/google";
import { headers } from "next/headers";
import { connection } from "next/server";
import { getTranslations } from "next-intl/server";
import { NONCE_HEADER } from "@/lib/content-security-policy";
import { OBA_API_PATH } from "@/lib/routes";
import { APP_TITLE, PAGE_TITLE_TEMPLATE } from "@/lib/page-title";
import { routing } from "@oba/shared/libs/i18n/routing";
import "../globals.css";
import { Providers } from "@/providers";
import { Locale } from "@oba/shared/types";
import { readRuntimeConfig } from "@oba/shared/lib/runtime-config";

/** The wide Korur face; Mail sets only its headings in it. */
const alexandria = Alexandria({
  subsets: ["latin", "latin-ext"],
  weight: ["500", "600"],
  variable: "--font-alexandria",
  display: "swap",
});

/** Mail is an app to read in, so its running text is a face made for screens. */
const inter = Inter({
  subsets: ["latin", "latin-ext"],
  variable: "--font-inter",
  display: "swap",
});

/**
 * Mail's `font-mono`: addresses compared letter by letter, and the headings in the top bar of
 * every page (400 body, 500 and 600 headings), so each weight has a real face.
 */
const jetBrainsMono = JetBrains_Mono({
  subsets: ["latin", "latin-ext"],
  weight: ["400", "500", "600"],
  variable: "--font-jetbrains-mono",
  display: "swap",
});

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("metadata");
  return {
    title: { default: APP_TITLE, template: PAGE_TITLE_TEMPLATE },
    description: t("description"),
  };
}

export function generateStaticParams() {
  return routing.locales.map((locale) => ({ locale }));
}

export default async function LocaleLayout({
  children,
  params,
}: Readonly<{
  children: React.ReactNode;
  params: Promise<{ locale: string }>;
}>) {
  const locale = (await params).locale as Locale;
  // The public URLs belong to the deployment, not the build: waiting for the
  // request keeps Next.js from prerendering them into a page at build time.
  await connection();
  // The browser never calls the API itself: only Mail's server holds the access
  // token, so the address the browser gets is Mail's own route.
  const runtimeConfig = { ...readRuntimeConfig(), apiBaseUrl: OBA_API_PATH };
  const nonce = (await headers()).get(NONCE_HEADER) ?? undefined;

  return (
    <html lang={locale} suppressHydrationWarning>
      <body
        className={`${alexandria.variable} ${inter.variable} ${jetBrainsMono.variable} font-sans antialiased`}
      >
        <Providers locale={locale} runtimeConfig={runtimeConfig} nonce={nonce}>
          {children}
        </Providers>
      </body>
    </html>
  );
}
