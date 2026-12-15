import fs from 'node:fs';
import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import express from 'express';
import nunjucks from 'nunjucks';
import {
  buildAllWorkModel,
  buildCaseDetailsModel,
  buildCreateCaseModel,
  buildFiltersResultsPageModel,
  buildFooterModel,
  buildHeaderModel,
  buildMyWorkModel,
  buildNoticeOfChangeModel,
  buildSearchCasesModel,
  buildWorkbasketFiltersModel
} from '../dist/index.js';
import {
  DEFAULT_CASE_RESULTS_SUMMARY,
  DEFAULT_CASE_RESULTS_TABLE,
  DEFAULT_FIND_CASE_FILTER_FIELDS,
  buildCaseResultsPagination
} from '../dist/filters/defaults.js';
import {
  createGovukNunjucksEnvironment,
  loadVisibleFixtures,
  renderGovukFixture,
  resolveGovukPaths,
  slugifyFixtureName,
  uniquifyFixtureHtml
} from '../lib/govuk-fixtures.mjs';
import {
  SHELL_NAV_ITEMS,
  SHELL_ROUTES,
  withCurrentNav
} from './shell-nav.mjs';
import { docweaveBrowserDir } from './build-docweave.mjs';
import {
  DEMO_ALL_WORK_SECTIONS,
  DEMO_CASE_DETAILS,
  DEMO_MY_WORK_SECTIONS,
  DEMO_WORK_FILTER_LOCATIONS
} from './sample-data.mjs';

const require = createRequire(import.meta.url);
const __dirname = path.dirname(fileURLToPath(import.meta.url));
const packageRoot = path.resolve(__dirname, '..');
const mojPackageRoot = path.dirname(
  require.resolve('@ministryofjustice/frontend/package.json')
);
const port = Number(process.env.PORT || 3001);
const demoBaseUrl = `http://localhost:${port}`;

const { distRoot, packageRoot: govukPackageRoot } = resolveGovukPaths();
const govukVersion = require(path.join(govukPackageRoot, 'package.json')).version;

const govukEnvironment = createGovukNunjucksEnvironment();
const fixtureComponents = await loadVisibleFixtures();

if (fixtureComponents.length === 0) {
  throw new Error('No GOV.UK Frontend fixtures found. Is govuk-frontend installed?');
}

const components = fixtureComponents.map((component) => ({
  name: component.name,
  fixtures: component.fixtures.map((fixture) => {
    const namespace = `${component.name}--${slugifyFixtureName(fixture.name)}`;
    const html = uniquifyFixtureHtml(
      renderGovukFixture(govukEnvironment, component.name, fixture.options),
      namespace
    );

    return {
      name: fixture.name,
      description: fixture.description,
      html
    };
  })
}));

const app = express();
app.disable('x-powered-by');

nunjucks.configure(
  [
    path.join(__dirname, 'views'),
    path.join(packageRoot, 'src', 'nunjucks'),
    distRoot
  ],
  {
    autoescape: true,
    express: app,
    trimBlocks: true,
    lstripBlocks: true
  }
);

app.use('/assets', express.static(path.join(__dirname, 'public')));
app.use('/assets/govuk', express.static(path.join(distRoot, 'govuk')));
app.use(
  '/assets/govuk/assets',
  express.static(path.join(distRoot, 'govuk', 'assets'))
);
app.use(
  '/assets/ui-component-lib',
  express.static(path.join(packageRoot, 'src', 'styles'))
);
app.use(
  '/assets/moj',
  express.static(
    path.join(mojPackageRoot, 'moj', 'components', 'sortable-table')
  )
);
// Docweave is built by demo/build-docweave.mjs (npm start / npm run dev).
const docweaveAvailable = fs.existsSync(path.join(docweaveBrowserDir, 'docweave.js'));
app.use('/assets/docweave', express.static(docweaveBrowserDir));
app.get('/assets/docweave-gallery.mjs', (_request, response) => {
  response.type('text/javascript');
  response.sendFile(path.join(__dirname, 'docweave-gallery.mjs'));
});
app.get('/assets/create-case-cascade.mjs', (_request, response) => {
  response.type('text/javascript');
  response.sendFile(
    path.join(packageRoot, 'src', 'create-case', 'create-case-cascade.mjs')
  );
});

/*
 * Demo-only: `?theme=judicial|solicitor|legalops` signs the shell in with a
 * role that the package's theme policy maps to that theme, so each header
 * variant can be previewed. The theme itself still comes from buildHeaderModel.
 */
const DEMO_THEME_ROLES = {
  judicial: ['caseworker-divorce-judge'],
  solicitor: ['pui-case-manager'],
  legalops: ['caseworker-civil']
};

function buildShellHeaderModel(currentPath, theme) {
  const headerModel = buildHeaderModel({
    xuiBaseUrl: demoBaseUrl,
    environment: 'aat',
    user: { roles: DEMO_THEME_ROLES[theme] ?? DEMO_THEME_ROLES.legalops }
  });

  // Replace role-derived XUI links with the local migration shell nav.
  headerModel.primaryNav.leftItems = withCurrentNav(SHELL_NAV_ITEMS, currentPath);
  headerModel.primaryNav.rightItems = [];
  headerModel.title.href = '/cases';

  return headerModel;
}

// Header model is per request (it depends on ?theme=), so it lives in res.locals.
app.use((request, response, next) => {
  const theme = typeof request.query.theme === 'string' ? request.query.theme : undefined;
  response.locals.headerModel = buildShellHeaderModel(request.path, theme);
  next();
});

function pageLocals(_currentPath, extras = {}) {
  return {
    govukVersion,
    components,
    footerModel: buildFooterModel({ xuiBaseUrl: demoBaseUrl }),
    ...extras
  };
}

app.get('/', (_request, response) => {
  response.redirect('/cases');
});

for (const route of SHELL_ROUTES) {
  app.get(route.path, (_request, response) => {
    if (route.path === '/cases') {
      response.render('cases.njk', pageLocals(route.path, {
        pageTitle: route.pageTitle,
        pageModel: buildFiltersResultsPageModel({
          heading: 'Case list',
          filters: buildWorkbasketFiltersModel(),
          resultsSummary: DEFAULT_CASE_RESULTS_SUMMARY,
          resultsTable: DEFAULT_CASE_RESULTS_TABLE,
          pagination: buildCaseResultsPagination('/cases')
        })
      }));
      return;
    }

    if (route.path === '/cases/case-search') {
      response.render('find-case.njk', pageLocals(route.path, {
        pageTitle: route.pageTitle,
        pageModel: buildFiltersResultsPageModel({
          heading: 'Search',
          filters: buildWorkbasketFiltersModel({
            form: { action: '/cases/case-search' },
            fields: DEFAULT_FIND_CASE_FILTER_FIELDS,
            showBackToTop: false
          }),
          resultsSummary: DEFAULT_CASE_RESULTS_SUMMARY,
          resultsTable: DEFAULT_CASE_RESULTS_TABLE,
          pagination: buildCaseResultsPagination('/cases/case-search')
        })
      }));
      return;
    }

    if (route.path === '/work/my-work/list') {
      response.render('my-work.njk', pageLocals(route.path, {
        pageTitle: route.pageTitle,
        myWorkModel: buildMyWorkModel({
          sections: DEMO_MY_WORK_SECTIONS,
          workFilter: { locationItems: DEMO_WORK_FILTER_LOCATIONS }
        })
      }));
      return;
    }

    if (route.path === '/work/all-work/tasks') {
      response.render('all-work.njk', pageLocals(route.path, {
        pageTitle: route.pageTitle,
        allWorkModel: buildAllWorkModel({
          sections: DEMO_ALL_WORK_SECTIONS,
          workFilter: { locationItems: DEMO_WORK_FILTER_LOCATIONS }
        })
      }));
      return;
    }

    if (route.path === '/search') {
      response.render('search.njk', pageLocals(route.path, {
        pageTitle: route.pageTitle,
        searchCasesModel: buildSearchCasesModel()
      }));
      return;
    }

    if (route.path === '/cases/case-filter') {
      response.render('create-case.njk', pageLocals(route.path, {
        pageTitle: route.pageTitle,
        createCaseModel: buildCreateCaseModel({
          // Match the ExUI Create case screenshot: jurisdiction chosen first.
          jurisdictionValue: 'DIVORCE'
        })
      }));
      return;
    }

    if (route.path === '/noc') {
      response.render('notice-of-change.njk', pageLocals(route.path, {
        pageTitle: route.pageTitle,
        noticeOfChangeModel: buildNoticeOfChangeModel()
      }));
      return;
    }

    response.render('shell.njk', pageLocals(route.path, {
      pageTitle: route.pageTitle,
      heading: route.heading,
      body: route.body
    }));
  });
}

/*
 * Case details (case view). ExUI serves it at /cases/case-details/<reference> and
 * /cases/case-details/<jurisdiction>/<case type>/<reference>; the demo answers both
 * with one sample PCS case under whatever 16-digit reference the URL names.
 */
function caseDetailsTabs(documentName) {
  const query = (documentName ?? '').trim().toLowerCase();
  return DEMO_CASE_DETAILS.tabs.map((tab) => {
    if (tab.kind !== 'caseFile' || !query) {
      return tab;
    }
    return {
      ...tab,
      searchValue: documentName,
      folders: tab.folders.map((folder) => ({
        ...folder,
        documents: folder.documents.filter((document) =>
          document.name.toLowerCase().includes(query)
        )
      }))
    };
  });
}

function caseReferenceOrNotFound(request, response) {
  const reference = request.params.caseReference.replace(/\D/g, '');
  if (reference.length !== 16) {
    response.status(404).render('shell.njk', pageLocals('/cases', {
      pageTitle: 'Case not found',
      heading: 'Case not found',
      body: 'Enter a 16-digit case reference, for example 1796-7445-9053-5240.'
    }));
    return undefined;
  }
  return reference;
}

function renderCaseDetails(request, response) {
  const caseReference = caseReferenceOrNotFound(request, response);
  if (!caseReference) {
    return;
  }
  const documentName = typeof request.query.documentName === 'string'
    ? request.query.documentName
    : undefined;
  const caseDetailsModel = buildCaseDetailsModel({
    ...DEMO_CASE_DETAILS,
    caseReference,
    tabs: caseDetailsTabs(documentName)
  });
  response.render('case-details.njk', pageLocals('/cases', {
    pageTitle: `Case details ${caseDetailsModel.caseReference}`,
    caseDetailsModel
  }));
}

function renderCaseEvent(request, response) {
  const caseReference = caseReferenceOrNotFound(request, response);
  if (!caseReference) {
    return;
  }
  const event = DEMO_CASE_DETAILS.events.find(
    (candidate) => candidate.id === request.query.event
  );
  response.render('shell.njk', pageLocals('/cases', {
    pageTitle: event ? event.name : 'Event not found',
    heading: event ? event.name : 'Event not found',
    body: event
      ? `The ${event.name} event for case ${caseReference} is not part of the demo yet.`
      : 'Choose an event from Next step on the case details page.'
  }));
}

app.get('/cases/case-details/:caseReference', renderCaseDetails);
app.get('/cases/case-details/:jurisdiction/:caseType/:caseReference', renderCaseDetails);
app.get('/cases/case-details/:caseReference/trigger', renderCaseEvent);

app.get('/components', (_request, response) => {
  response.render('components.njk', pageLocals('/components', {
    pageTitle: 'GOV.UK Frontend components',
    fixtureGallery: true,
    docweaveAvailable
  }));
});

const server = app.listen(port, () => {
  console.log(`Manage Cases GOV.UK shell: ${demoBaseUrl}/cases`);
  console.log(`Component gallery: ${demoBaseUrl}/components`);
  if (!docweaveAvailable) {
    console.warn('Docweave is not built, so the gallery will not show it. Run npm run build:docweave.');
  }
  console.log(
    `Rendering ${components.length} components / ${
      components.reduce((count, component) => count + component.fixtures.length, 0)
    } fixtures from govuk-frontend@${govukVersion}`
  );
});

server.on('error', (error) => {
  if (error.code === 'EADDRINUSE') {
    console.error(
      `Port ${port} is already in use. Stop the other process, or start with PORT=<free-port> npm start.`
    );
    process.exit(1);
  }
  throw error;
});

