import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ArrowLeft, Pause, Play, RefreshCw, Trash2 } from 'lucide-react';
import { jobsAPI } from '../api/client';
import Navbar from '../components/Navbar';
import StatusBadge from '../components/StatusBadge';

function formatTime(iso) {
  if (!iso) return '—';
  return new Date(iso).toLocaleString();
}

export default function JobDetails({ theme, toggleTheme }) {
  const { jobId } = useParams();
  const [job, setJob] = useState(null);
  const [history, setHistory] = useState([]);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    try {
      const [jobRes, histRes] = await Promise.all([
        jobsAPI.get(`/api/v1/jobs/${jobId}`),
        jobsAPI.get(`/api/v1/jobs/${jobId}/history?limit=50`),
      ]);
      setJob(jobRes.data);
      setHistory(Array.isArray(histRes.data) ? histRes.data : []);
      setError('');
    } catch (err) {
      setError(err.response?.data?.message || 'Unable to load job details');
    } finally {
      setLoading(false);
    }
  }, [jobId]);

  useEffect(() => {
    load();
    const id = setInterval(load, 5000);
    return () => clearInterval(id);
  }, [load]);

  async function runAction(actionFn) {
    try {
      await actionFn();
      await load();
    } catch (err) {
      setError(err.response?.data?.message || 'Action failed');
    }
  }

  return (
    <div className="min-h-screen">
      <Navbar theme={theme} toggleTheme={toggleTheme} />

      <main className="mx-auto max-w-5xl px-4 py-8 sm:px-6">
        <div className="mb-5 flex items-center justify-between">
          <Link
            to="/dashboard"
            className="inline-flex items-center gap-1.5 text-sm font-medium text-slate-600 hover:text-indigo-600 dark:text-slate-400 dark:hover:text-indigo-400"
          >
            <ArrowLeft className="h-4 w-4" />
            Back to Dashboard
          </Link>
          <button
            type="button"
            onClick={load}
            className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-medium hover:bg-slate-100 dark:border-slate-800 dark:hover:bg-slate-900"
          >
            <RefreshCw className="h-3.5 w-3.5" />
            Refresh
          </button>
        </div>

        {error && (
          <div className="mb-4 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700 dark:border-rose-900 dark:bg-rose-950/60 dark:text-rose-300">
            {error}
          </div>
        )}

        {loading || !job ? (
          <p className="py-10 text-center text-slate-500">Loading job details...</p>
        ) : (
          <div className="space-y-6">
            <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-xs dark:border-slate-800 dark:bg-slate-900/50">
              <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
                <div>
                  <div className="flex items-center gap-3">
                    <h1 className="text-2xl font-bold">{job.name}</h1>
                    <StatusBadge status={job.status} />
                  </div>
                  {job.description && (
                    <p className="mt-1 text-sm text-slate-600 dark:text-slate-400">{job.description}</p>
                  )}
                  <p className="mt-2 font-mono text-xs text-slate-500">{job.jobId}</p>
                </div>
                <div className="flex gap-2">
                  {job.status === 'SCHEDULED' && (
                    <button
                      type="button"
                      onClick={() => runAction(() => jobsAPI.patch(`/api/v1/jobs/${job.jobId}/pause`))}
                      className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 px-3 py-1.5 text-sm font-medium hover:bg-slate-100 dark:border-slate-700 dark:hover:bg-slate-800"
                    >
                      <Pause className="h-4 w-4" />
                      Pause
                    </button>
                  )}
                  {job.status === 'PAUSED' && (
                    <button
                      type="button"
                      onClick={() => runAction(() => jobsAPI.patch(`/api/v1/jobs/${job.jobId}/resume`))}
                      className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-600 px-3 py-1.5 text-sm font-medium text-white hover:bg-emerald-500"
                    >
                      <Play className="h-4 w-4" />
                      Resume
                    </button>
                  )}
                  {!['RUNNING', 'SUCCESS', 'FAILED', 'CANCELLED'].includes(job.status) && (
                    <button
                      type="button"
                      onClick={() => runAction(() => jobsAPI.delete(`/api/v1/jobs/${job.jobId}`))}
                      className="inline-flex items-center gap-1.5 rounded-lg bg-rose-600 px-3 py-1.5 text-sm font-medium text-white hover:bg-rose-500"
                    >
                      <Trash2 className="h-4 w-4" />
                      Cancel
                    </button>
                  )}
                </div>
              </div>

              <dl className="mt-6 grid grid-cols-2 gap-4 text-sm sm:grid-cols-4">
                <div>
                  <dt className="text-xs text-slate-500">Type</dt>
                  <dd className="mt-0.5 font-mono">{job.jobType}</dd>
                </div>
                <div>
                  <dt className="text-xs text-slate-500">Schedule</dt>
                  <dd className="mt-0.5">{job.scheduleType}</dd>
                </div>
                <div>
                  <dt className="text-xs text-slate-500">Timezone</dt>
                  <dd className="mt-0.5">{job.timezone}</dd>
                </div>
                <div>
                  <dt className="text-xs text-slate-500">Retries</dt>
                  <dd className="mt-0.5">
                    {job.retryCount} / {job.maxRetries}
                  </dd>
                </div>
                <div>
                  <dt className="text-xs text-slate-500">Scheduled At</dt>
                  <dd className="mt-0.5">{formatTime(job.scheduledAt)}</dd>
                </div>
                <div>
                  <dt className="text-xs text-slate-500">Execution Bucket</dt>
                  <dd className="mt-0.5 font-mono text-xs">{job.executionBucket}</dd>
                </div>
                {job.intervalSeconds && (
                  <div>
                    <dt className="text-xs text-slate-500">Interval</dt>
                    <dd className="mt-0.5">{job.intervalSeconds}s</dd>
                  </div>
                )}
                {job.cronExpression && (
                  <div>
                    <dt className="text-xs text-slate-500">Cron</dt>
                    <dd className="mt-0.5 font-mono text-xs">{job.cronExpression}</dd>
                  </div>
                )}
              </dl>

              {job.payload && (
                <div className="mt-5">
                  <h3 className="mb-1 text-xs font-medium text-slate-500">Payload</h3>
                  <pre className="overflow-x-auto rounded-lg bg-slate-100 p-3 font-mono text-xs dark:bg-slate-950">
                    {job.payload}
                  </pre>
                </div>
              )}
            </section>

            <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-xs dark:border-slate-800 dark:bg-slate-900/50">
              <h2 className="mb-4 text-lg font-semibold">Execution History</h2>
              {history.length === 0 ? (
                <p className="py-6 text-center text-sm text-slate-500">No execution attempts recorded yet.</p>
              ) : (
                <div className="space-y-3">
                  {history.map((item) => (
                    <div
                      key={item.executionId}
                      className="rounded-xl border border-slate-200 p-4 dark:border-slate-800"
                    >
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <div className="flex items-center gap-2.5">
                          <StatusBadge status={item.status} />
                          <span className="text-xs font-medium text-slate-600 dark:text-slate-400">
                            Attempt #{item.attemptNumber}
                          </span>
                        </div>
                        <span className="font-mono text-xs text-slate-500">{item.executionId}</span>
                      </div>
                      <div className="mt-2 grid grid-cols-1 gap-1 text-xs text-slate-600 dark:text-slate-400 sm:grid-cols-2">
                        <p>Started: {formatTime(item.startedAt)}</p>
                        <p>Completed: {formatTime(item.completedAt)}</p>
                      </div>
                      {item.result && (
                        <p className="mt-2 rounded-md bg-emerald-50 px-2.5 py-1.5 font-mono text-xs text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-300">
                          {item.result}
                        </p>
                      )}
                      {item.errorMessage && (
                        <p className="mt-2 rounded-md bg-rose-50 px-2.5 py-1.5 font-mono text-xs text-rose-800 dark:bg-rose-950/60 dark:text-rose-300">
                          {item.errorMessage}
                        </p>
                      )}
                    </div>
                  ))}
                </div>
              )}
            </section>
          </div>
        )}
      </main>
    </div>
  );
}
