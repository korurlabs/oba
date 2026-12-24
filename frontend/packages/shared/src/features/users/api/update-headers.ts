/**
 * What an app adds to the headers of `PUT /users/me` in the browser. Mail names
 * the user its page belongs to, so its server can refuse a save from the page
 * of somebody who is no longer the one signed in. A save takes the headers
 * when the user asks for it: until it is sent, the page may change to another
 * user.
 */
let headers: Readonly<Record<string, string>> = {};

export function setUserUpdateHeaders(next: Readonly<Record<string, string>>): void {
  headers = next;
}

export function getUserUpdateHeaders(): Readonly<Record<string, string>> {
  return headers;
}
