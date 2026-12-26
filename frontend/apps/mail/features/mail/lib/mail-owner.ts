/**
 * Whose mail something belongs to: one user in one organization. Mail and
 * unsent text are kept under it, because colleagues share an organization and
 * can sign in one after the other in the same browser.
 */
export function mailOwner(
  userId: string | null | undefined,
  organizationId: string | null | undefined
): string | null {
  return organizationId ? `${userId ?? ""}/${organizationId}` : null;
}
