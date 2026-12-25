import { createApiClient } from "@oba/shared/api/axios";

// The address is resolved per request from the run-time config: the API itself
// on the server, Mail's own route to it in the browser.
export const api = createApiClient();
