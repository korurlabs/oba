import process from "node:process";
import createNextConfig from "@oba/shared/next.config.mjs";
import createNextIntlPlugin from "next-intl/plugin";

const withNextIntl = createNextIntlPlugin("./lib/i18n/request.ts");

/**
 * In production Traefik sends `/office` on the Otak host to the office
 * editor before Next sees it. Devstack sets `EURO_OFFICE_DEV_PROXY_URL` to
 * its local proxy in front of the editor, so the browser reaches the editor
 * on the Otak origin there too; without it no rewrite exists.
 */
const euroOfficeDevProxyUrl = process.env.EURO_OFFICE_DEV_PROXY_URL;

/** @type {import('next').NextConfig} */
const nextConfig = createNextConfig({
  async rewrites() {
    if (!euroOfficeDevProxyUrl) return [];
    return [{ source: "/office/:path*", destination: `${euroOfficeDevProxyUrl}/office/:path*` }];
  },
  async redirects() {
    return [
      // The Battlefield and the older `/board` lead page were removed; bookmarks
      // and shared links to them land on the relations list. URLs carry no locale
      // (localePrefix "never"); a typed or linked prefix keeps its locale, so the
      // proxy still applies it to the new path. The locales match
      // `SUPPORTED_LOCALES` in lib/i18n/supported-locales.ts.
      { source: "/board", destination: "/relations", permanent: true },
      { source: "/battlefield", destination: "/relations", permanent: true },
      { source: "/:locale(en|nl|tr)/board", destination: "/:locale/relations", permanent: true },
      {
        source: "/:locale(en|nl|tr)/battlefield",
        destination: "/:locale/relations",
        permanent: true,
      },
    ];
  },
});

export default withNextIntl(nextConfig);
