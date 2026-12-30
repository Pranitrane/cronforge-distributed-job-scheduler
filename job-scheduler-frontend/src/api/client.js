import axios from 'axios';

const AUTH_BASE_URL = import.meta.env.VITE_AUTH_API_URL || 'http://localhost:8083';
const JOBS_BASE_URL = import.meta.env.VITE_JOBS_API_URL || 'http://localhost:8081';

export const TOKEN_KEYS = {
  access: 'cronforge.accessToken',
  refresh: 'cronforge.refreshToken',
  email: 'cronforge.userEmail',
};

export function saveAuthSession({ accessToken, refreshToken, email }) {
  localStorage.setItem(TOKEN_KEYS.access, accessToken);
  if (refreshToken) {
    localStorage.setItem(TOKEN_KEYS.refresh, refreshToken);
  }
  if (email) {
    localStorage.setItem(TOKEN_KEYS.email, email);
  }
}

export function clearAuthSession() {
  localStorage.removeItem(TOKEN_KEYS.access);
  localStorage.removeItem(TOKEN_KEYS.refresh);
  localStorage.removeItem(TOKEN_KEYS.email);
}

export function getAccessToken() {
  return localStorage.getItem(TOKEN_KEYS.access);
}

export function getUserEmail() {
  return localStorage.getItem(TOKEN_KEYS.email) || '';
}

export const authAPI = axios.create({
  baseURL: AUTH_BASE_URL,
  headers: { 'Content-Type': 'application/json' },
  timeout: 10000,
});

export const jobsAPI = axios.create({
  baseURL: JOBS_BASE_URL,
  headers: { 'Content-Type': 'application/json' },
  timeout: 10000,
});

jobsAPI.interceptors.request.use((config) => {
  const token = getAccessToken();
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

// Single-flight refresh queue prevents concurrent 401s from rotating the refresh token multiple times.
let isRefreshing = false;
let pendingQueue = [];

function resolveQueue(error, newAccessToken = null) {
  pendingQueue.forEach(({ resolve, reject }) => {
    if (error) {
      reject(error);
    } else {
      resolve(newAccessToken);
    }
  });
  pendingQueue = [];
}

jobsAPI.interceptors.response.use(
  (response) => response,
  async (error) => {
    const originalRequest = error.config;
    if (error.response?.status !== 401 || originalRequest?._retry) {
      return Promise.reject(error);
    }

    const refreshToken = localStorage.getItem(TOKEN_KEYS.refresh);
    if (!refreshToken) {
      clearAuthSession();
      window.dispatchEvent(new CustomEvent('cronforge:sessionExpired'));
      return Promise.reject(error);
    }

    if (isRefreshing) {
      return new Promise((resolve, reject) => {
        pendingQueue.push({ resolve, reject });
      }).then((newToken) => {
        originalRequest.headers.Authorization = `Bearer ${newToken}`;
        return jobsAPI(originalRequest);
      });
    }

    originalRequest._retry = true;
    isRefreshing = true;

    try {
      const { data } = await authAPI.post('/auth/refresh', { refreshToken });
      saveAuthSession(data);
      resolveQueue(null, data.accessToken);
      originalRequest.headers.Authorization = `Bearer ${data.accessToken}`;
      return jobsAPI(originalRequest);
    } catch (refreshError) {
      resolveQueue(refreshError, null);
      clearAuthSession();
      window.dispatchEvent(new CustomEvent('cronforge:sessionExpired'));
      return Promise.reject(refreshError);
    } finally {
      isRefreshing = false;
    }
  }
);
