import { Link, useNavigate } from 'react-router-dom';
import { Clock3, LogOut, Moon, Sun } from 'lucide-react';
import { authAPI, clearAuthSession, getUserEmail, TOKEN_KEYS } from '../api/client';

export default function Navbar({ theme, toggleTheme }) {
  const navigate = useNavigate();
  const email = getUserEmail();

  async function handleLogout() {
    const refreshToken = localStorage.getItem(TOKEN_KEYS.refresh);
    if (refreshToken) {
      try {
        await authAPI.post('/auth/logout', { refreshToken });
      } catch {
        // Always clear local session even if token was already revoked.
      }
    }
    clearAuthSession();
    navigate('/login', { replace: true });
  }

  return (
    <header className="sticky top-0 z-20 border-b border-slate-200 bg-white/80 backdrop-blur dark:border-slate-800 dark:bg-slate-950/80">
      <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4 sm:px-6">
        <Link to="/dashboard" className="flex items-center gap-2.5 font-semibold tracking-tight">
          <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-indigo-600 text-white shadow-sm">
            <Clock3 className="h-5 w-5" />
          </span>
          <span className="text-lg">CronForge</span>
        </Link>

        <div className="flex items-center gap-3">
          {email && (
            <span className="hidden text-sm text-slate-600 dark:text-slate-400 sm:inline">
              {email}
            </span>
          )}
          <button
            type="button"
            onClick={toggleTheme}
            className="rounded-lg border border-slate-200 p-2 text-slate-600 hover:bg-slate-100 dark:border-slate-800 dark:text-slate-300 dark:hover:bg-slate-900"
            title="Toggle theme"
          >
            {theme === 'dark' ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
          </button>
          <button
            type="button"
            onClick={handleLogout}
            className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 px-3 py-1.5 text-sm font-medium text-slate-700 hover:bg-slate-100 dark:border-slate-800 dark:text-slate-200 dark:hover:bg-slate-900"
          >
            <LogOut className="h-4 w-4" />
            Logout
          </button>
        </div>
      </div>
    </header>
  );
}
