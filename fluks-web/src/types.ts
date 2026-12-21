export interface AuthConfig {
  enabled: boolean;
  issuer: string;
  clientId: string;
  emailConfigured: boolean;
}

export interface Source {
  id: string;
  userId: string;
  name: string;
  type: 'RSS' | 'ATOM' | 'GITHUB_RELEASES' | 'MAVEN_CENTRAL' | 'YOUTUBE' | string;
  url: string;
  category: string;
  tags: string;
  enabled: boolean;
  lastPolledAt?: string;
  lastError?: string;
}

export interface FeedItem {
  id: string;
  userId: string;
  sourceId: string;
  sourceName: string;
  fingerprint: string;
  title: string;
  url: string;
  author: string;
  summary: string;
  tags: string;
  priority: 'NORMAL' | 'HIGHLIGHT' | 'URGENT' | 'MUTED' | string;
  readFlag: boolean;
  starred: boolean;
  readLater: boolean;
  publishedAt: string;
  fetchedAt: string;
}

export interface AlertRule {
  id: string;
  userId: string;
  name: string;
  pattern: string;
  isRegex: boolean;
  action: 'HIGHLIGHT' | 'URGENT' | 'MUTE' | 'TAG' | string;
  targetTag: string;
  enabled: boolean;
}

export interface PollResponse {
  sourcesPolled: number;
  newItems: number;
  urgentAlerts: number;
  errors: string[];
}

export interface DigestPreview {
  unreadCount: number;
  emailConfigured: boolean;
  previewText: string;
}
