<div align="center">

<img src="fluks-web/public/logo.svg" alt="Fluks Logo" width="84" />

# Fluks

**Self-hosted personal watch & smart alert aggregator by [FuzzyForge](https://fuzzyforge.org/)**

*French version: [README.fr.md](README.fr.md) · Documentation: [fluks.fuzzyforge.org](https://fluks.fuzzyforge.org/)*

</div>

---

## ✨ Features

- **Unified multi-source ingestion (Apache Camel 4)**: RSS 2.0, Atom 1.0 (blogs, webzines, `lists.apache.org`), **GitHub Releases** (`owner/repo`), **Maven Central** (`groupId:artifactId`), and **YouTube** Atom channels.
- **Anti-noise rules & deduplication**: SHA-256 URL fingerprinting + keyword/regex rules (`URGENT`, `HIGHLIGHT`, `MUTE`, `TAG`).
- **Embedded full-text search (Apache Lucene 10)**: fast, zero-server-overhead weighted search across titles, summaries, tags, sources, and authors.
- **Email digests & urgent alerts**: powered by Apache Camel (`camel-mail`), designed with an extensible channel model (Web Push / Firebase ready for v2).
- **OIDC SSO + Passkeys**: compatible with **Pocket ID v3** and **Keycloak 26**, plus zero-auth local dev mode.
- **FuzzyForge dark-first PWA**: React 19 + TypeScript, lightweight enough to run on a Raspberry Pi.

## 🚀 Quick Start (Local)

```bash
# 1. Start PostgreSQL
docker run --rm --name fluks-pg -e POSTGRES_DB=fluks -e POSTGRES_USER=fluks -e POSTGRES_PASSWORD=fluks -p 5432:5432 postgres:16-alpine

# 2. Run backend (Java 21 + Yupiik Fusion)
mvn -f fluks-backend/pom.xml compile exec:java

# 3. Run frontend PWA (React 19 + Vite)
cd fluks-web && npm install && npm run dev
```

## 📄 License

Apache License 2.0 — see [LICENSE](LICENSE).
