/**
 * Dashboard Loading State
 * Next.js shows this while a page of the shell loads: the channel list
 * beside the message area, in the look of the shell.
 */
export default function ChatLoading() {
  return (
    <div className="flex h-full min-h-0">
      <div className="border-border hidden w-64 shrink-0 space-y-3 border-r p-4 md:block">
        {Array.from({ length: 6 }).map((_, i) => (
          <div key={i} className="bg-muted h-6 w-full animate-pulse rounded-md" />
        ))}
      </div>
      <div className="flex min-w-0 flex-1 flex-col gap-4 p-6">
        <div className="bg-muted h-8 w-48 animate-pulse rounded-md" />
        {Array.from({ length: 5 }).map((_, i) => (
          <div key={i} className="bg-muted h-12 w-full animate-pulse rounded-md" />
        ))}
      </div>
    </div>
  );
}
