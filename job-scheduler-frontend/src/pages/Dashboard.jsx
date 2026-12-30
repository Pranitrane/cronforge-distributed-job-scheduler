import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { Pause, Play, Plus, RefreshCw, Search, Trash2 } from 'lucide-react';
import { jobsAPI } from '../api/client';
import Navbar from '../components/Navbar';
import StatusBadge from '../components/StatusBadge';
import CreateJobModal from '../components/CreateJobModal';

const STATUS_FILTERS = ['ALL', 'SCHEDULED', 'QUEUED', 'RUNNING', 'SUCCESS', 'FAILED', 'PAUSED', 'CANCELLED'];

function formatTime(iso) {
  if (!iso) return '—';
  return new Date(iso).toLocaleString();
}

export default function Dashboard({ theme, toggleTheme }) {
  const [jobs, setJobs] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [autoRefresh, setAutoRefresh] = useState(true);
  const [modalOpen, setModalOpen] = useState(false);

  const fetchJobs = useCallback(async () => {
    try {
      const { data } = await jobsAPI.get('/api/v1/jobs?limit=50');
      setJobs(Array.isArray(data) ? data : []);
      setError('');
    } catch (err) {
      setError(err.response?.data?.message || 'Could not load jobs');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    fetchJobs();
  }, [fetchJobs]);

  useEffect(() => {
    if (!autoRefresh) return undefined;
    const id = setInterval(fetchJobs, 5000);
    return () => clearInterval(id);
  }, [autoRefresh, fetchJobs]);

  const stats = useMemo(() => {
    return {
      total: jobs.length,
      scheduled: jobs.filter((j) => j.status === 'SCHEDULED' || j.status === 'QUEUED' || j.status === 'RUNNING').length,
      succeeded: jobs.filter((j) => j.status === 'SUCCESS').length,
      failed: jobs.filter((j) => j.status === 'FAILED').length,
    };
  }, [jobs]);

  const filteredJobs = useMemo(() => {
    return jobs.filter((job) => {
      const matchesStatus = statusFilter === 'ALL' || job.status === statusFilter;
      const q = search.trim().toLowerCase();
      const matchesSearch =
        !q || job.name.toLowerCase().includes(q) || (job.jobType || '').toLowerCase().includes(q);
      return matchesStatus && matchesSearch;
    });
  }, [jobs, search, statusFilter]);

  async function runAction(actionFn) {
    try {
      await actionFn();
      await fetchJobs();
    } catch (err) {
      setError(err.response?.data?.message || 'Action failed');
    }
  }

  return (
    <div className="min-h-screen">
      <Navbar theme={theme} toggleTheme={toggleTheme} />

      <main className="mx-auto max-w-6xl px-4 py-8 sm:px-6">
        <div className="mb-6 flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <h1 className="text-2xl font-bold tracking-tight">Scheduled Jobs</h1>
            <p className="text-sm text-slate-500 dark:text-slate-400">
              Monitor, control, and inspect distributed job executions
            </p>
          </div>
          <div className="flex items-center gap-2.5">
            <label className="flex cursor-pointer items-center gap-2 rounded-lg border border-slate-200 px-3 py-2 text-xs font-medium text-slate-600 dark:border-slate-800 dark:text-slate-300">
              <input
                type="checkbox"
                checked={autoRefresh}
                onChange={(e) => setAutoRefresh(e.target.checked)}
                className="accent-indigo-600"
              />
              Auto-refresh (5s)
            </label>
            <button
              type="button"
              onClick={fetchJobs}
              className="rounded-lg border border-slate-200 p-2 text-slate-600 hover:bg-slate-100 dark:border-slate-800 dark:text-slate-300 dark:hover:bg-slate-900"
              title="Refresh now"
            >
              <RefreshCw className="h-4 w-4" />
            </button>
            <button
              type="button"
              onClick={() => setModalOpen(true)}
              className="inline-flex items-center gap-1.5 rounded-lg bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-500"
            >
              <Plus className="h-4 w-4" />
              New Job
            </button>
          </div>
        </div>

        <div className="mb-6 grid grid-cols-2 gap-4 sm:grid-cols-4">
          {[
            { label: 'Total Jobs', value: stats.total, color: 'text-slate-900 dark:text-white' },
            { label: 'Active / Pending', value: stats.scheduled, color: 'text-sky-600 dark:text-sky-400' },
            { label: 'Succeeded', value: stats.succeeded, color: 'text-emerald-600 dark:text-emerald-400' },
            { label: 'Failed', value: stats.failed, color: 'text-rose-600 dark:text-rose-400' },
          ].map((card) => (
            <div
              key={card.label}
              className="rounded-xl border border-slate-200 bg-white p-4 shadow-xs dark:border-slate-800 dark:bg-slate-900/50"
            >
              <p className="text-xs font-medium text-slate-500 dark:text-slate-400">{card.label}</p>
              <p className={`mt-1 text-2xl font-bold ${card.color}`}>{card.value}</p>
            </div>
          ))}
        </div>

        <div className="mb-4 flex flex-col gap-3 sm:flex-row">
          <div className="relative flex-1">
            <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-slate-400" />
            <input
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search by job name or type..."
              className="w-full rounded-lg border border-slate-200 bg-white py-2 pl-9 pr-3 text-sm focus:border-indigo-500 focus:outline-none dark:border-slate-800 dark:bg-slate-900"
            />
          </div>
          <select
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm dark:border-slate-800 dark:bg-slate-900"
          >
            {STATUS_FILTERS.map((s) => (
              <option key={s} value={s}>
                {s === 'ALL' ? 'All Statuses' : s}
              </option>
            ))}
          </select>
        </div>

        {error && (
          <div className="mb-4 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700 dark:border-rose-900 dark:bg-rose-950/60 dark:text-rose-300">
            {error}
          </div>
        )}

        <div className="overflow-hidden rounded-xl border border-slate-200 bg-white shadow-xs dark:border-slate-800 dark:bg-slate-900/50">
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase tracking-wider text-slate-500 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-400">
                <tr>
                  <th className="px-4 py-3">Name</th>
                  <th className="px-4 py-3">Type</th>
                  <th className="px-4 py-3">Schedule</th>
                  <th className="px-4 py-3">Status</th>
                  <th className="px-4 py-3">Next / Scheduled</th>
                  <th className="px-4 py-3 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-slate-800/80">
                {loading ? (
                  <tr>
                    <td colSpan={6} className="px-4 py-10 text-center text-slate-500">
                      Loading jobs...
                    </td>
                  </tr>
                ) : filteredJobs.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="px-4 py-10 text-center text-slate-500">
                      No jobs found. Click &quot;New Job&quot; to schedule one.
                    </td>
                  </tr>
                ) : (
                  filteredJobs.map((job) => (
                    <tr key={job.jobId} className="hover:bg-slate-50/70 dark:hover:bg-slate-800/40">
                      <td className="px-4 py-3 font-medium">
                        <Link
                          to={`/jobs/${job.jobId}`}
                          className="text-indigo-600 hover:underline dark:text-indigo-400"
                        >
                          {job.name}
                        </Link>
                      </td>
                      <td className="px-4 py-3 font-mono text-xs">{job.jobType}</td>
                      <td className="px-4 py-3 text-xs text-slate-600 dark:text-slate-400">
                        {job.scheduleType === 'RECURRING_FIXED_INTERVAL'
                          ? `Every ${job.intervalSeconds}s`
                          : job.scheduleType === 'RECURRING_CRON'
                            ? job.cronExpression
                            : job.scheduleType}
                      </td>
                      <td className="px-4 py-3">
                        <StatusBadge status={job.status} />
                      </td>
                      <td className="px-4 py-3 text-xs text-slate-600 dark:text-slate-400">
                        {formatTime(job.scheduledAt)}
                      </td>
                      <td className="px-4 py-3">
                        <div className="flex justify-end gap-1.5">
                          {job.status === 'SCHEDULED' && (
                            <button
                              type="button"
                              onClick={() => runAction(() => jobsAPI.patch(`/api/v1/jobs/${job.jobId}/pause`))}
                              title="Pause"
                              className="rounded-md p-1.5 text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800"
                            >
                              <Pause className="h-4 w-4" />
                            </button>
                          )}
                          {job.status === 'PAUSED' && (
                            <button
                              type="button"
                              onClick={() => runAction(() => jobsAPI.patch(`/api/v1/jobs/${job.jobId}/resume`))}
                              title="Resume"
                              className="rounded-md p-1.5 text-emerald-600 hover:bg-emerald-50 dark:text-emerald-400 dark:hover:bg-emerald-950/60"
                            >
                              <Play className="h-4 w-4" />
                            </button>
                          )}
                          {!['RUNNING', 'SUCCESS', 'FAILED', 'CANCELLED'].includes(job.status) && (
                            <button
                              type="button"
                              onClick={() => runAction(() => jobsAPI.delete(`/api/v1/jobs/${job.jobId}`))}
                              title="Cancel"
                              className="rounded-md p-1.5 text-rose-600 hover:bg-rose-50 dark:text-rose-400 dark:hover:bg-rose-950/60"
                            >
                              <Trash2 className="h-4 w-4" />
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      </main>

      <CreateJobModal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        onCreated={() => fetchJobs()}
      />
    </div>
  );
}
