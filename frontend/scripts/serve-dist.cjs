// Sert le build de production (dist/frontend/browser/<langue>) comme en prod : fichiers compressés,
// /api proxifié vers le backend, routes Angular renvoyées sur l'index de leur langue
// (base href /fr/, /en/, /es/ ; « / » reçoit l'index français).
// Utilisé par Lighthouse CI : auditer `ng serve` mesurerait du code non minifié et non compressé.
const fs = require('fs');
const path = require('path');
const express = require('express');
const compression = require('compression');
const { createProxyMiddleware } = require('http-proxy-middleware');

const root = path.resolve(__dirname, '..', 'dist', 'frontend', 'browser');
const port = Number(process.env.PORT || 4200);
const backend = process.env.BACKEND_URL || 'http://localhost:8080';
const locales = fs.readdirSync(root).filter((d) => fs.existsSync(path.join(root, d, 'index.html')));
const defaultLocale = locales.includes('fr') ? 'fr' : locales[0];

const app = express();
app.use(compression());
app.use(createProxyMiddleware({ pathFilter: '/api', target: backend, changeOrigin: true }));
app.use(express.static(root, { index: false, maxAge: '1h' }));
// Comme infra/nginx.conf : sans langue dans l'adresse, les fichiers du français (robots.txt, service-worker.js…).
app.use(express.static(path.join(root, defaultLocale), { index: false, maxAge: '1h' }));
app.use((req, res) => {
  const first = req.path.split('/')[1];
  const locale = locales.includes(first) ? first : defaultLocale;
  res.sendFile(path.join(root, locale, 'index.html'));
});
app.listen(port, () => console.log(`dist servi sur http://localhost:${port} (api -> ${backend})`));
