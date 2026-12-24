/**
 * Leaves the page for `url`. A module of its own, so that a test can record the
 * navigation instead of performing it.
 */
export function openInSameTab(url: string): void {
  window.location.assign(url);
}
