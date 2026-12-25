import process from "node:process";
import createNextConfig from "@oba/shared/next.config.mjs";
import createNextIntlPlugin from "next-intl/plugin";

const withNextIntl = createNextIntlPlugin("./lib/i18n/request.ts");

/**
 * The office editor opens documents under `/office` on the Drive host; in
 * production the ingress sends that path to the editor before Next sees it.
 * Devstack sets `EURO_OFFICE_DEV_PROXY_URL` to its local proxy in front of
 * the editor, so the browser reaches the editor on the Drive origin there too;
 * without it no rewrite exists.
 */
const euroOfficeDevProxyUrl = process.env.EURO_OFFICE_DEV_PROXY_URL;

/** @type {import('next').NextConfig} */
const nextConfig = createNextConfig({
  async rewrites() {
    if (!euroOfficeDevProxyUrl) return [];
    return [{ source: "/office/:path*", destination: `${euroOfficeDevProxyUrl}/office/:path*` }];
  },
});

export default withNextIntl(nextConfig);
