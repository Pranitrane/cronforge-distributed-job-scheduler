import { useState } from 'react';
import { X } from 'lucide-react';
import { jobsAPI } from '../api/client';

const COMMON_TIMEZONES = ['UTC', 'Asia/Kolkata', 'America/New_York', 'America/Los_Angeles', 'Europe/London'];

function defaultFutureLocalInput() {
  const date = new Date(Date.now() + 2 * 60 * 1000);
  const offset = date.getTimezoneOffset() * 60000;
  return new Date(date.getTime() - offset).toISOString().slice(0, 16);
}

export default function CreateJobModal({ open, onClose, onCreated }) {
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [jobType, setJobType] = useState('NOOP');
  const [scheduleType, setScheduleType] = useState('ONE_TIME_IMMEDIATE');
  const [scheduledAtLocal, setScheduledAtLocal] = useState(defaultFutureLocalInput);
  const [intervalSeconds, setIntervalSeconds] = useState(60);
  const [cronExpression, setCronExpression] = useState('0 */5 * * * *');
  const [timezone, setTimezone] = useState('Asia/Kolkata');
  const [maxRetries, setMaxRetries] = useState(3);
  const [httpUrl, setHttpUrl] = useState('https://httpbin.org/get');
  const [httpMethod, setHttpMethod] = useState('GET');
  const [httpBody, setHttpBody] = useState('');
  const [noopPayload, setNoopPayload] = useState('{"source":"dashboard"}');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');

  if (!open) return null;

  async function handleSubmit(e) {
    e.preventDefault();
    setError('');
    setSubmitting(true);

    try {
      const payload =
        jobType === 'HTTP'
          ? JSON.stringify({
              url: httpUrl.trim(),
              method: httpMethod,
              body: httpBody.trim() || undefined,
            })
          : noopPayload.trim() || null;

      const body = {
        name: name.trim(),
        description: description.trim() || null,
        jobType,
        payload,
        scheduleType,
        timezone,
        maxRetries: Number(maxRetries),
      };

      if (scheduleType === 'ONE_TIME_SCHEDULED') {
        body.scheduledAt = new Date(scheduledAtLocal).toISOString();
      } else if (scheduleType === 'RECURRING_FIXED_INTERVAL') {
        body.intervalSeconds = Number(intervalSeconds);
      } else if (scheduleType === 'RECURRING_CRON') {
        body.cronExpression = cronExpression.trim();
      }

      const { data } = await jobsAPI.post('/api/v1/jobs', body);
      setName('');
      setDescription('');
      onCreated(data);
      onClose();
    } catch (err) {
      const msg =
        err.response?.data?.message ||
        (err.response?.data?.validationErrors &&
          Object.values(err.response.data.validationErrors).join(', ')) ||
        'Failed to create job';
      setError(msg);
    } finally {
      setSubmitting(false);
    }
  }

  const inputClass =
    'w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/20 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100';
  const labelClass = 'mb-1 block text-xs font-medium text-slate-600 dark:text-slate-400';

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4 backdrop-blur-xs">
      <div className="max-h-[90vh] w-full max-w-xl overflow-y-auto rounded-2xl border border-slate-200 bg-white p-6 shadow-xl dark:border-slate-800 dark:bg-slate-950">
        <div className="mb-5 flex items-center justify-between">
          <h2 className="text-lg font-semibold">Schedule New Job</h2>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg p-1.5 text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-900"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        {error && (
          <div className="mb-4 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700 dark:border-rose-900 dark:bg-rose-950/60 dark:text-rose-300">
            {error}
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label className={labelClass}>Job Name *</label>
            <input
              required
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g., Daily Billing Sync"
              className={inputClass}
            />
          </div>

          <div>
            <label className={labelClass}>Description</label>
            <input
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Optional description"
              className={inputClass}
            />
          </div>

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div>
              <label className={labelClass}>Job Type</label>
              <select value={jobType} onChange={(e) => setJobType(e.target.value)} className={inputClass}>
                <option value="NOOP">NOOP (Safe Test)</option>
                <option value="HTTP">HTTP Webhook</option>
              </select>
            </div>
            <div>
              <label className={labelClass}>Schedule Type</label>
              <select
                value={scheduleType}
                onChange={(e) => setScheduleType(e.target.value)}
                className={inputClass}
              >
                <option value="ONE_TIME_IMMEDIATE">Run Immediately</option>
                <option value="ONE_TIME_SCHEDULED">Scheduled (One-Time)</option>
                <option value="RECURRING_FIXED_INTERVAL">Recurring (Fixed Interval)</option>
                <option value="RECURRING_CRON">Recurring (Cron)</option>
              </select>
            </div>
          </div>

          {scheduleType === 'ONE_TIME_SCHEDULED' && (
            <div>
              <label className={labelClass}>Scheduled Time (Local)</label>
              <input
                type="datetime-local"
                required
                value={scheduledAtLocal}
                onChange={(e) => setScheduledAtLocal(e.target.value)}
                className={inputClass}
              />
            </div>
          )}

          {scheduleType === 'RECURRING_FIXED_INTERVAL' && (
            <div>
              <label className={labelClass}>Interval (Seconds, min 10)</label>
              <input
                type="number"
                min="10"
                required
                value={intervalSeconds}
                onChange={(e) => setIntervalSeconds(e.target.value)}
                className={inputClass}
              />
            </div>
          )}

          {scheduleType === 'RECURRING_CRON' && (
            <div>
              <label className={labelClass}>Spring 6-Field Cron (sec min hour day month dow)</label>
              <input
                required
                value={cronExpression}
                onChange={(e) => setCronExpression(e.target.value)}
                placeholder="0 */5 * * * *"
                className={`${inputClass} font-mono`}
              />
            </div>
          )}

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div>
              <label className={labelClass}>Timezone</label>
              <select value={timezone} onChange={(e) => setTimezone(e.target.value)} className={inputClass}>
                {COMMON_TIMEZONES.map((tz) => (
                  <option key={tz} value={tz}>
                    {tz}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className={labelClass}>Max Retries (0–10)</label>
              <input
                type="number"
                min="0"
                max="10"
                required
                value={maxRetries}
                onChange={(e) => setMaxRetries(e.target.value)}
                className={inputClass}
              />
            </div>
          </div>

          {jobType === 'HTTP' ? (
            <div className="space-y-3 rounded-xl border border-slate-200 bg-slate-50 p-3.5 dark:border-slate-800 dark:bg-slate-900/60">
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-4">
                <div className="sm:col-span-1">
                  <label className={labelClass}>Method</label>
                  <select value={httpMethod} onChange={(e) => setHttpMethod(e.target.value)} className={inputClass}>
                    <option value="GET">GET</option>
                    <option value="POST">POST</option>
                    <option value="PUT">PUT</option>
                    <option value="PATCH">PATCH</option>
                    <option value="DELETE">DELETE</option>
                  </select>
                </div>
                <div className="sm:col-span-3">
                  <label className={labelClass}>URL *</label>
                  <input
                    type="url"
                    required
                    value={httpUrl}
                    onChange={(e) => setHttpUrl(e.target.value)}
                    placeholder="https://example.com/webhook"
                    className={inputClass}
                  />
                </div>
              </div>
              {['POST', 'PUT', 'PATCH'].includes(httpMethod) && (
                <div>
                  <label className={labelClass}>JSON Request Body</label>
                  <textarea
                    rows={3}
                    value={httpBody}
                    onChange={(e) => setHttpBody(e.target.value)}
                    placeholder='{"event":"sync"}'
                    className={`${inputClass} font-mono`}
                  />
                </div>
              )}
            </div>
          ) : (
            <div>
              <label className={labelClass}>Payload (Optional JSON)</label>
              <textarea
                rows={2}
                value={noopPayload}
                onChange={(e) => setNoopPayload(e.target.value)}
                className={`${inputClass} font-mono`}
              />
            </div>
          )}

          <div className="flex justify-end gap-2.5 pt-2">
            <button
              type="button"
              onClick={onClose}
              className="rounded-lg border border-slate-200 px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-100 dark:border-slate-700 dark:text-slate-300 dark:hover:bg-slate-900"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-500 disabled:opacity-60"
            >
              {submitting ? 'Scheduling...' : 'Schedule Job'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
