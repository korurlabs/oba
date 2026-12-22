/** Backend routes that search items to mention, resolve them and list where an item is mentioned. */
export const MENTION_ROUTES = {
  targets: "/mentions/targets",
  resolve: "/mentions/resolve",
  mentionedIn: "/mentions/mentioned-in",
} as const;
