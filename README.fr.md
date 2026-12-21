<div align="center">

<img src="fluks-web/public/logo.svg" alt="Logo Fluks" width="84" />

# Fluks

**Agrégateur de veille personnelle et d'alertes intelligentes auto-hébergé par [FuzzyForge](https://fuzzyforge.org/)**

*English version: [README.md](README.md) · Documentation : [fluks.fuzzyforge.org/fr/](https://fluks.fuzzyforge.org/fr/)*

</div>

---

## ✨ Fonctionnalités

- **Ingestion multi-sources unifiée (Apache Camel 4)** : RSS 2.0, Atom 1.0 (blogs, webzines, listes `lists.apache.org`), **GitHub Releases** (`owner/repo`), **Maven Central** (`groupId:artifactId`) et chaînes **YouTube** (Atom natif sans clé API).
- **Règles anti-bruit & déduplication** : empreinte SHA-256 + règles par mots-clés ou regex (`URGENT`, `HIGHLIGHT`, `MUTE`, `TAG`).
- **Recherche plein texte embarquée (Apache Lucene 10)** : recherche instantanée multi-champs sans serveur externe.
- **Digests & alertes Email (SMTP)** : propulsés par Apache Camel (`camel-mail`), avec architecture prête pour le Web Push / Firebase en v2.
- **SSO OIDC + Passkeys** : compatible **Pocket ID v3** et **Keycloak 26** (partageable avec Katalog), plus un mode dev local sans authentification.
- **PWA React 19 au skin FuzzyForge** : sobre, sombre par défaut et taillée pour un Raspberry Pi.

## 🚀 Démarrage rapide (local)

```bash
# 1. Démarrer PostgreSQL
docker run --rm --name fluks-pg -e POSTGRES_DB=fluks -e POSTGRES_USER=fluks -e POSTGRES_PASSWORD=fluks -p 5432:5432 postgres:16-alpine

# 2. Lancer le backend (Java 21 + Yupiik Fusion)
mvn -f fluks-backend/pom.xml compile exec:java

# 3. Lancer la PWA (React 19 + Vite)
cd fluks-web && npm install && npm run dev
```

## 📄 Licence

Apache License 2.0 — voir [LICENSE](LICENSE).
