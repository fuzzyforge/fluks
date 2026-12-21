import type { AlertRule, AuthConfig, DigestPreview, FeedItem, PollResponse, Source } from './types';

function authHeaders(): Record<string, string> {
  const token = sessionStorage.getItem('fluks_access_token');
  return token ? { Authorization: `Bearer ${token}` } : {};
}

async function req<T>(url: string, init?: RequestInit): Promise<T> {
  const res = await fetch(url, {
    ...init,
    headers: {
      'Content-Type': 'application/json',
      ...authHeaders(),
      ...(init?.headers || {}),
    },
  });
  if (!res.ok) {
    const text = await res.text();
    throw new Error(text || `HTTP ${res.status}`);
  }
  if (res.status === 204) {
    return undefined as T;
  }
  return res.json() as Promise<T>;
}

export const api = {
  authConfig: () => req<AuthConfig>('/api/auth/config'),
  listSources: () => req<Source[]>('/api/sources'),
  createSource: (payload: Partial<Source>) =>
    req<Source>('/api/sources', { method: 'POST', body: JSON.stringify(payload) }),
  deleteSource: (id: string) => req<void>(`/api/sources/${id}`, { method: 'DELETE' }),
  pollSource: (id: string) => req<PollResponse>(`/api/sources/${id}/poll`, { method: 'POST' }),
  pollAll: () => req<PollResponse>('/api/sources/poll-all', { method: 'POST' }),

  listItems: (params: { q?: string; filter?: string; sourceId?: string; tag?: string }) => {
    const qs = new URLSearchParams();
    if (params.q?.trim()) qs.set('q', params.q.trim());
    if (params.filter && params.filter !== 'all') qs.set('filter', params.filter);
    if (params.sourceId) qs.set('sourceId', params.sourceId);
    if (params.tag) qs.set('tag', params.tag);
    const suffix = qs.toString() ? `?${qs.toString()}` : '';
    return req<FeedItem[]>(`/api/items${suffix}`);
  },
  patchItem: (id: string, patch: Partial<Pick<FeedItem, 'readFlag' | 'starred' | 'readLater'>>) =>
    req<FeedItem>(`/api/items/${id}`, { method: 'PUT', body: JSON.stringify(patch) }),
  markAllRead: () => req<{ updated: number }>('/api/items/mark-all-read', { method: 'POST' }),

  listRules: () => req<AlertRule[]>('/api/rules'),
  createRule: (payload: Partial<AlertRule>) =>
    req<AlertRule>('/api/rules', { method: 'POST', body: JSON.stringify(payload) }),
  deleteRule: (id: string) => req<void>(`/api/rules/${id}`, { method: 'DELETE' }),

  digestPreview: () => req<DigestPreview>('/api/digest/preview'),
  sendDigest: (to?: string) =>
    req<{ sent: boolean; emailConfigured: boolean }>('/api/digest/send', {
      method: 'POST',
      body: JSON.stringify({ to: to || '' }),
    }),
};
