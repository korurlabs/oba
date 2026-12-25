import { createApiClient } from "@oba/shared/api/axios";

// The address is resolved per request from the run-time config: the API itself
// on the server, Mail's own route to it in the browser.
// Nothing is sent again by itself: a mail whose answer got lost may be on its way already.
export const api = createApiClient({ maxRetries: 0 });
