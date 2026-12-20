/**
 * Hands text to the browser as a file download. Used for a file the API
 * answers through the authenticated client, which a plain link cannot fetch
 * because the request needs the bearer token and the organization header.
 */
export function saveTextFile(fileName: string, content: string, type: string): void {
  const url = URL.createObjectURL(new Blob([content], { type }));
  const link = document.createElement("a");
  link.href = url;
  link.download = fileName;
  document.body.appendChild(link);
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}
