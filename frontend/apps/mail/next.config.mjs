import createNextConfig from "@oba/shared/next.config.mjs";
import createNextIntlPlugin from "next-intl/plugin";

const withNextIntl = createNextIntlPlugin("./lib/i18n/request.ts");

// Mail's access token opens the user's mailbox, so it stays out of the session the other Oba apps share.
export default withNextIntl(createNextConfig({ env: { OBA_AUTH_SESSION: "mail" } }));
