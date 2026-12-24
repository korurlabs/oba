/**
 * Dashboard Loading State
 * Next.js shows this while a page of the shell loads: the outline of the
 * list and the mail beside it.
 */
export default function MailLoading() {
  return (
    <div className="flex min-h-0 flex-1 gap-3 p-3" aria-busy="true">
      <div className="bg-card hidden w-[392px] shrink-0 space-y-3 rounded-[20px] p-5 lg:block">
        {Array.from({ length: 6 }).map((_, i) => (
          <div key={i} className="bg-muted h-14 w-full animate-pulse rounded-xl" />
        ))}
      </div>
      <div className="bg-card flex-1 space-y-4 rounded-[20px] p-7">
        <div className="bg-muted h-7 w-80 max-w-full animate-pulse rounded-md" />
        <div className="bg-muted h-32 w-full animate-pulse rounded-xl" />
      </div>
    </div>
  );
}
