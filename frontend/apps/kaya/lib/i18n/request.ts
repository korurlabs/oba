import { getRequestConfig } from "next-intl/server";

import { LOCALE, messages } from "./messages";

/** Server components, such as page metadata, read the same locale and messages as the client provider. */
export default getRequestConfig(() => ({ locale: LOCALE, messages }));
