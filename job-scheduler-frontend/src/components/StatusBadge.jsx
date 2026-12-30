const STATUS_STYLES = {
  CREATED: 'bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-300',
  SCHEDULED: 'bg-sky-100 text-sky-700 dark:bg-sky-900/50 dark:text-sky-300',
  QUEUED: 'bg-indigo-100 text-indigo-700 dark:bg-indigo-900/50 dark:text-indigo-300',
  RUNNING: 'bg-amber-100 text-amber-700 dark:bg-amber-900/50 dark:text-amber-300',
  SUCCESS: 'bg-emerald-100 text-emerald-700 dark:bg-emerald-900/50 dark:text-emerald-300',
  FAILED: 'bg-rose-100 text-rose-700 dark:bg-rose-900/50 dark:text-rose-300',
  RETRY_PENDING: 'bg-orange-100 text-orange-700 dark:bg-orange-900/50 dark:text-orange-300',
  PAUSED: 'bg-zinc-200 text-zinc-700 dark:bg-zinc-800 dark:text-zinc-300',
  CANCELLED: 'bg-neutral-200 text-neutral-600 dark:bg-neutral-800 dark:text-neutral-400',
};

export default function StatusBadge({ status }) {
  const classes = STATUS_STYLES[status] || STATUS_STYLES.CREATED;
  return (
    <span className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold ${classes}`}>
      {status === 'RUNNING' && (
        <span className="mr-1.5 h-1.5 w-1.5 animate-pulse rounded-full bg-amber-500" />
      )}
      {status}
    </span>
  );
}
