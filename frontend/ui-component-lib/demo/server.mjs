import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import express from 'express';
import nunjucks from 'nunjucks';
import { buildFooterModel, buildHeaderModel } from '../dist/index.js';

const require = createRequire(import.meta.url);
const packageRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const govukDistRoot = path.resolve(path.dirname(require.resolve('govuk-frontend')), '..');
const port = Number(process.env.PORT || 3000);
const demoBaseUrl = `http://localhost:${port}`;

const app = express();

nunjucks.configure(
  [
    path.join(packageRoot, 'demo', 'views'),
    path.join(packageRoot, 'src', 'nunjucks'),
    govukDistRoot
  ],
  {
    autoescape: true,
    express: app
  }
);

app.use(
  '/assets/ui-component-lib',
  express.static(path.join(packageRoot, 'src', 'styles'))
);
app.use(
  '/assets/govuk',
  express.static(path.join(govukDistRoot, 'govuk'))
);

function pageLocals() {
  const headerModel = buildHeaderModel({
    xuiBaseUrl: demoBaseUrl,
    environment: 'aat',
    user: { roles: ['caseworker-civil'] }
  });

  const caseList = headerModel.primaryNav.leftItems.find((item) => item.text === 'Case list');
  if (caseList) {
    caseList.href = '/cases';
  }

  return {
    pageTitle: 'Case list',
    headerModel,
    footerModel: buildFooterModel({ xuiBaseUrl: demoBaseUrl })
  };
}

app.get('/', (_request, response) => {
  response.redirect('/cases');
});

app.get('/cases', (_request, response) => {
  response.render('cases.njk', pageLocals());
});

app.listen(port, () => {
  console.log(`UI component lib shell: ${demoBaseUrl}/cases`);
});
