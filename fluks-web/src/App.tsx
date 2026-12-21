import { useCallback, useEffect, useState } from 'react';
import {
  Bell,
  Bookmark,
  Check,
  CheckCheck,
  ExternalLink,
  Mail,
  Plus,
  RefreshCw,
  Rss,
  Search,
  Sliders,
  Star,
  Trash2,
} from 'lucide-react';
import { api } from './api';
import type { AlertRule, DigestPreview, FeedItem, Source } from './types';

type Tab = 'feed' | 'sources' | 'rules';
type FeedFilter = 'all' | 'unread' | 'urgent' | 'highlight' | 'starred' | 'read_later';

const SOURCE_PRESETS = [
  { label: 'Apache Camel Releases', type: 'GITHUB_RELEASES', url: 'apache/camel', category: 'Apache', tags: 'apache,camel' },
  { label: 'Yupiik Fusion Releases', type: 'GITHUB_RELEASES', url: 'yupiik/fusion', category: 'Java', tags: 'java,yupiik' },
  { label: 'Apache Camel Blog', type: 'RSS', url: 'https://camel.apache.org/blog/index.xml', category: 'Apache', tags: 'apache,camel' },
  { label: 'Maven: camel-core', type: 'MAVEN_CENTRAL', url: 'org.apache.camel:camel-core', category: 'Maven', tags: 'maven,camel' },
];

export function App() {
  const [tab, setTab] = useState<Tab>('feed');
  const [items, setItems] = useState<FeedItem[]>([]);
  const [sources, setSources] = useState<Source[]>([]);
  const [rules, setRules] = useState<AlertRule[]>([]);
  const [digest, setDigest] = useState<DigestPreview | null>(null);

  const [query, setQuery] = useState('');
  const [filter, setFilter] = useState<FeedFilter>('all');
  const [selectedSourceId, setSelectedSourceId] = useState('');
  const [polling, setPolling] = useState(false);
  const [toast, setToast] = useState<string | null>(null);

  // Source form
  const [srcName, setSrcName] = useState('');
  const [srcType, setSrcType] = useState('RSS');
  const [srcUrl, setSrcUrl] = useState('');
  const [srcCategory, setSrcCategory] = useState('Tech');
  const [srcTags, setSrcTags] = useState('');

  // Rule form
  const [ruleName, setRuleName] = useState('');
  const [rulePattern, setRulePattern] = useState('');
  const [ruleRegex, setRuleRegex] = useState(false);
  const [ruleAction, setRuleAction] = useState('HIGHLIGHT');
  const [ruleTag, setRuleTag] = useState('');
  const [digestEmail, setDigestEmail] = useState('');

  const notify = useCallback((msg: string) => {
    setToast(msg);
    window.setTimeout(() => setToast(null), 3500);
  }, []);

  const loadItems = useCallback(async () => {
    try {
      const data = await api.listItems({ q: query, filter, sourceId: selectedSourceId || undefined });
      setItems(data);
    } catch {
      // keep current items when backend is offline
    }
  }, [query, filter, selectedSourceId]);

  const loadMeta = useCallback(async () => {
    try {
      const [s, r] = await Promise.all([api.listSources(), api.listRules()]);
      setSources(s);
      setRules(r);
    } catch {
      // ignore if backend not started yet
    }
  }, []);

  useEffect(() => {
    loadMeta();
  }, [loadMeta]);

  useEffect(() => {
    const id = window.setTimeout(() => {
      loadItems();
    }, 200);
    return () => window.clearTimeout(id);
  }, [loadItems]);

  useEffect(() => {
    if (tab === 'rules') {
      api.digestPreview().then(setDigest).catch(() => setDigest(null));
    }
  }, [tab]);

  const handlePollAll = async () => {
    setPolling(true);
    try {
      const res = await api.pollAll();
      notify(`${res.sourcesPolled} source(s) interrogée(s) · ${res.newItems} nouvel(aux) article(s)`);
      await Promise.all([loadItems(), loadMeta()]);
    } catch (e) {
      notify(`Erreur de synchronisation : ${(e as Error).message}`);
    } finally {
      setPolling(false);
    }
  };

  const handleCreateSource = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!srcName.trim() || !srcUrl.trim()) return;
    try {
      await api.createSource({
        name: srcName.trim(),
        type: srcType,
        url: srcUrl.trim(),
        category: srcCategory.trim() || 'Tech',
        tags: srcTags.trim(),
        enabled: true,
      });
      setSrcName('');
      setSrcUrl('');
      setSrcTags('');
      notify('Source ajoutée');
      await loadMeta();
    } catch (err) {
      notify(`Erreur : ${(err as Error).message}`);
    }
  };

  const handleCreateRule = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!ruleName.trim() || !rulePattern.trim()) return;
    try {
      await api.createRule({
        name: ruleName.trim(),
        pattern: rulePattern.trim(),
        isRegex: ruleRegex,
        action: ruleAction,
        targetTag: ruleTag.trim(),
        enabled: true,
      });
      setRuleName('');
      setRulePattern('');
      setRuleTag('');
      notify('Règle enregistrée');
      await loadMeta();
    } catch (err) {
      notify(`Erreur : ${(err as Error).message}`);
    }
  };

  const toggleItem = async (item: FeedItem, field: 'readFlag' | 'starred' | 'readLater') => {
    const updated = await api.patchItem(item.id, { [field]: !item[field] });
    setItems((prev) => prev.map((it) => (it.id === item.id ? updated : it)));
  };

  const unreadCount = items.filter((i) => !i.readFlag).length;

  return (
    <>
      <header className="app-header">
        <div className="header-inner">
          <div className="brand">
            <img src="/logo.svg" alt="Fluks" />
            <div>
              <div className="brand-title">Fluks</div>
              <div className="brand-sub">FuzzyForge · Veille &amp; Alertes</div>
            </div>
          </div>

          <nav className="tabs" aria-label="Navigation principale">
            <button className={`tab-btn ${tab === 'feed' ? 'active' : ''}`} onClick={() => setTab('feed')}>
              <Rss size={15} /> Flux ({unreadCount})
            </button>
            <button className={`tab-btn ${tab === 'sources' ? 'active' : ''}`} onClick={() => setTab('sources')}>
              <Bell size={15} /> Sources ({sources.length})
            </button>
            <button className={`tab-btn ${tab === 'rules' ? 'active' : ''}`} onClick={() => setTab('rules')}>
              <Sliders size={15} /> Règles &amp; Digest
            </button>
          </nav>

          <button className="btn btn-primary" onClick={handlePollAll} disabled={polling}>
            <RefreshCw size={15} className={polling ? 'spin' : ''} />
            {polling ? 'Sync…' : 'Synchroniser'}
          </button>
        </div>
      </header>

      <main className="main-container">
        {tab === 'feed' && (
          <>
            <div className="toolbar">
              <div className="search-box">
                <Search size={16} color="#a1a1b0" />
                <input
                  value={query}
                  onChange={(e) => setQuery(e.target.value)}
                  placeholder="Recherche plein texte Apache Lucene (titre, résumé, tag, source)…"
                />
              </div>
              <button
                className="btn"
                onClick={async () => {
                  const res = await api.markAllRead();
                  notify(`${res.updated} article(s) marqué(s) comme lus`);
                  await loadItems();
                }}
              >
                <CheckCheck size={15} /> Tout lire
              </button>
            </div>

            <div className="chip-row">
              {(
                [
                  ['all', 'Tous'],
                  ['unread', 'Non lus'],
                  ['urgent', 'Urgents'],
                  ['highlight', 'Mis en avant'],
                  ['starred', 'Favoris'],
                  ['read_later', 'À lire plus tard'],
                ] as [FeedFilter, string][]
              ).map(([key, label]) => (
                <button
                  key={key}
                  className={`chip ${filter === key ? 'active' : ''}`}
                  onClick={() => setFilter(key)}
                >
                  {label}
                </button>
              ))}
              {sources.length > 0 && (
                <select
                  aria-label="Filtrer par source"
                  value={selectedSourceId}
                  onChange={(e) => setSelectedSourceId(e.target.value)}
                  style={{
                    background: 'var(--surface)',
                    border: '1px solid var(--border)',
                    borderRadius: '999px',
                    color: 'var(--text)',
                    padding: '4px 12px',
                    fontSize: '0.78rem',
                  }}
                >
                  <option value="">Toutes les sources</option>
                  {sources.map((s) => (
                    <option key={s.id} value={s.id}>
                      {s.name}
                    </option>
                  ))}
                </select>
              )}
            </div>

            {items.length === 0 ? (
              <div className="card empty-state">
                <p>Aucun article pour le moment.</p>
                <p>Ajoutez une source (RSS, GitHub Releases, Maven Central ou YouTube) puis cliquez sur « Synchroniser ».</p>
              </div>
            ) : (
              <div className="item-list">
                {items.map((item) => (
                  <article
                    key={item.id}
                    className={`card item-card ${item.readFlag ? 'read' : ''} ${
                      item.priority === 'URGENT' ? 'urgent' : item.priority === 'HIGHLIGHT' ? 'highlight' : ''
                    }`}
                  >
                    <div className="item-meta">
                      <span className="badge badge-sky">{item.sourceName}</span>
                      {item.priority === 'URGENT' && <span className="badge badge-urgent">Urgent</span>}
                      {item.priority === 'HIGHLIGHT' && <span className="badge badge-highlight">★ Highlight</span>}
                      {item.author && <span>· {item.author}</span>}
                      <span>· {item.publishedAt?.slice(0, 10)}</span>
                    </div>
                    <h3 className="item-title">
                      <a href={item.url} target="_blank" rel="noreferrer">
                        {item.title} <ExternalLink size={13} style={{ verticalAlign: 'middle' }} />
                      </a>
                    </h3>
                    {item.summary && <p className="item-summary">{item.summary}</p>}
                    <div className="item-footer">
                      <div className="tag-list">
                        {item.tags
                          .split(',')
                          .filter((t) => t.trim())
                          .map((t) => (
                            <span key={t} className="tag">
                              #{t.trim()}
                            </span>
                          ))}
                      </div>
                      <div style={{ display: 'flex', gap: 6 }}>
                        <button className="btn" onClick={() => toggleItem(item, 'readFlag')} title="Marquer lu / non lu">
                          <Check size={14} /> {item.readFlag ? 'Lu' : 'Lire'}
                        </button>
                        <button className="btn" onClick={() => toggleItem(item, 'starred')} title="Favori">
                          <Star size={14} color={item.starred ? '#fbbf24' : 'currentColor'} />
                        </button>
                        <button className="btn" onClick={() => toggleItem(item, 'readLater')} title="À lire plus tard">
                          <Bookmark size={14} color={item.readLater ? '#38bdf8' : 'currentColor'} />
                        </button>
                      </div>
                    </div>
                  </article>
                ))}
              </div>
            )}
          </>
        )}

        {tab === 'sources' && (
          <div className="grid-2">
            <form className="card" onSubmit={handleCreateSource}>
              <h2 style={{ marginTop: 0 }}>Ajouter une source</h2>
              <div className="chip-row">
                {SOURCE_PRESETS.map((p) => (
                  <button
                    type="button"
                    key={p.label}
                    className="chip"
                    onClick={() => {
                      setSrcName(p.label);
                      setSrcType(p.type);
                      setSrcUrl(p.url);
                      setSrcCategory(p.category);
                      setSrcTags(p.tags);
                    }}
                  >
                    + {p.label}
                  </button>
                ))}
              </div>
              <div className="form-row">
                <label>Nom</label>
                <input value={srcName} onChange={(e) => setSrcName(e.target.value)} placeholder="Ex. Apache Camel Blog" required />
              </div>
              <div className="form-row">
                <label>Type de source</label>
                <select value={srcType} onChange={(e) => setSrcType(e.target.value)}>
                  <option value="RSS">RSS 2.0 / Atom (blogs, webzines, lists.apache.org)</option>
                  <option value="GITHUB_RELEASES">GitHub Releases (ex. apache/camel)</option>
                  <option value="MAVEN_CENTRAL">Maven Central (ex. org.apache.camel:camel-core)</option>
                  <option value="YOUTUBE">YouTube (ID de chaîne ou URL Atom)</option>
                </select>
              </div>
              <div className="form-row">
                <label>URL ou identifiant court</label>
                <input
                  value={srcUrl}
                  onChange={(e) => setSrcUrl(e.target.value)}
                  placeholder="https://... ou owner/repo ou groupId:artifactId"
                  required
                />
              </div>
              <div className="form-row">
                <label>Tags par défaut (séparés par des virgules)</label>
                <input value={srcTags} onChange={(e) => setSrcTags(e.target.value)} placeholder="apache,java,metal" />
              </div>
              <button className="btn btn-primary" type="submit">
                <Plus size={15} /> Ajouter la source
              </button>
            </form>

            <div className="card">
              <h2 style={{ marginTop: 0 }}>Sources configurées ({sources.length})</h2>
              {sources.length === 0 ? (
                <p style={{ color: 'var(--muted)' }}>Aucune source pour l&apos;instant. Utilisez un preset à gauche pour démarrer !</p>
              ) : (
                <div className="item-list">
                  {sources.map((s) => (
                    <div key={s.id} style={{ borderBottom: '1px solid var(--border)', paddingBottom: 12 }}>
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                        <div>
                          <strong>{s.name}</strong>{' '}
                          <span className="badge badge-sky">{s.type}</span>
                          <div style={{ fontSize: '0.78rem', color: 'var(--muted)', wordBreak: 'break-all' }}>{s.url}</div>
                          {s.lastError && <div style={{ fontSize: '0.76rem', color: 'var(--danger)' }}>⚠ {s.lastError}</div>}
                        </div>
                        <div style={{ display: 'flex', gap: 6 }}>
                          <button
                            className="btn"
                            onClick={async () => {
                              const r = await api.pollSource(s.id);
                              notify(`${s.name} : ${r.newItems} nouvel(aux) article(s)`);
                              await Promise.all([loadItems(), loadMeta()]);
                            }}
                          >
                            <RefreshCw size={14} />
                          </button>
                          <button
                            className="btn btn-danger"
                            onClick={async () => {
                              await api.deleteSource(s.id);
                              notify('Source supprimée');
                              await Promise.all([loadItems(), loadMeta()]);
                            }}
                          >
                            <Trash2 size={14} />
                          </button>
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        )}

        {tab === 'rules' && (
          <div className="grid-2">
            <div className="card">
              <h2 style={{ marginTop: 0 }}>Règles anti-bruit &amp; alertes</h2>
              <form onSubmit={handleCreateRule} style={{ marginBottom: 20 }}>
                <div className="form-row">
                  <label>Nom de la règle</label>
                  <input value={ruleName} onChange={(e) => setRuleName(e.target.value)} placeholder="Ex. Releases Camel critiques" required />
                </div>
                <div className="form-row">
                  <label>Mots-clés (virgules) ou expression régulière</label>
                  <input value={rulePattern} onChange={(e) => setRulePattern(e.target.value)} placeholder="camel-4,CVE,yupiik" required />
                </div>
                <div className="form-row">
                  <label>Action</label>
                  <select value={ruleAction} onChange={(e) => setRuleAction(e.target.value)}>
                    <option value="HIGHLIGHT">★ Highlight (mettre en avant)</option>
                    <option value="URGENT">🚨 Urgent (alerte email immédiate)</option>
                    <option value="MUTE">🔇 Mute (masquer du flux)</option>
                    <option value="TAG">🏷️ Tag uniquement</option>
                  </select>
                </div>
                <div className="form-row">
                  <label>Tag à appliquer (optionnel)</label>
                  <input value={ruleTag} onChange={(e) => setRuleTag(e.target.value)} placeholder="prioritaire" />
                </div>
                <label style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: '0.84rem', marginBottom: 12 }}>
                  <input type="checkbox" checked={ruleRegex} onChange={(e) => setRuleRegex(e.target.checked)} />
                  Interpréter comme expression régulière (Regex)
                </label>
                <button className="btn btn-primary" type="submit">
                  <Plus size={15} /> Ajouter la règle
                </button>
              </form>

              <div className="item-list">
                {rules.map((r) => (
                  <div key={r.id} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', borderTop: '1px solid var(--border)', paddingTop: 10 }}>
                    <div>
                      <strong>{r.name}</strong>{' '}
                      <span className={`badge ${r.action === 'URGENT' ? 'badge-urgent' : 'badge-highlight'}`}>{r.action}</span>
                      <div style={{ fontSize: '0.78rem', color: 'var(--muted)' }}>
                        <code>{r.pattern}</code> {r.isRegex ? '(regex)' : ''} {r.targetTag ? `→ #${r.targetTag}` : ''}
                      </div>
                    </div>
                    <button
                      className="btn btn-danger"
                      onClick={async () => {
                        await api.deleteRule(r.id);
                        notify('Règle supprimée');
                        await loadMeta();
                      }}
                    >
                      <Trash2 size={14} />
                    </button>
                  </div>
                ))}
              </div>
            </div>

            <div className="card">
              <h2 style={{ marginTop: 0 }}>Digest Email (Apache Camel SMTP)</h2>
              <p style={{ fontSize: '0.86rem', color: 'var(--muted)' }}>
                Statut SMTP :{' '}
                <strong style={{ color: digest?.emailConfigured ? '#4ade80' : '#fbbf24' }}>
                  {digest?.emailConfigured ? 'Configuré et prêt' : 'Mode aperçu (SMTP non configuré)'}
                </strong>
              </p>
              <div className="form-row">
                <label>Destinataire (optionnel, sinon valeur par défaut)</label>
                <input value={digestEmail} onChange={(e) => setDigestEmail(e.target.value)} placeholder="vous@exemple.org" />
              </div>
              <button
                className="btn btn-primary"
                style={{ marginBottom: 14 }}
                onClick={async () => {
                  const res = await api.sendDigest(digestEmail);
                  notify(res.sent ? 'Digest envoyé par email !' : 'Aucun email envoyé (SMTP non configuré ou 0 non lus)');
                }}
              >
                <Mail size={15} /> Envoyer le digest ({digest?.unreadCount ?? 0} non lus)
              </button>
              <pre className="digest-pre">{digest?.previewText || 'Aucun article non lu à inclure dans le digest.'}</pre>
            </div>
          </div>
        )}
      </main>

      {toast && <div className="toast">{toast}</div>}
    </>
  );
}
