import { createRequire } from "node:module";
import path from "node:path";

import express, { type Express, type RequestHandler } from "express";
import nunjucks from "nunjucks";
import type { ViteDevServer } from "vite";

import { docsPageView } from "../../docs/render.js";

const require = createRequire(import.meta.url);
const govukFrontendRoot = path.dirname(
  require.resolve("govuk-frontend/package.json"),
);

export interface AppOptions {
  development?: boolean;
  projectRoot?: string;
  vite?: ViteDevServer;
  assetPath?: string;
  templateProxy?: RequestHandler;
  templatesMode?: "standalone" | "backend";
}

/**
 * The playground and the documentation are both Nunjucks views, so every
 * GOV.UK component on them is rendered by its govuk-frontend macro.
 */
export function configureViews(
  projectRoot: string,
  options: nunjucks.ConfigureOptions = {},
): nunjucks.Environment {
  const environment = nunjucks.configure(
    [
      path.join(projectRoot, "examples", "court-order", "views"),
      path.join(projectRoot, "examples", "docs", "views"),
      path.join(govukFrontendRoot, "dist"),
    ],
    { autoescape: true, ...options },
  );
  environment.addGlobal("docs", docsPageView());
  return environment;
}

export function createApp({
  development = false,
  projectRoot = process.cwd(),
  vite,
  assetPath = "/assets",
  templateProxy,
  templatesMode = "standalone",
}: AppOptions = {}): Express {
  const app = express();

  app.disable("x-powered-by");
  app.set("view engine", "njk");

  configureViews(projectRoot, { express: app, noCache: development });

  app.use(
    "/assets",
    express.static(path.join(projectRoot, "dist", "public", "assets")),
  );
  app.use(
    "/assets",
    express.static(
      path.join(govukFrontendRoot, "dist", "govuk", "assets"),
    ),
  );

  if (vite) app.use(vite.middlewares);
  if (templateProxy) {
    app.use("/docweave/templates", express.json(), templateProxy);
  }

  const today = new Date();
  Object.assign(app.locals, {
    assetPath,
    development,
    templatesMode,
    orderDate: {
      day: today.getDate(),
      month: today.getMonth() + 1,
      year: today.getFullYear(),
    },
    initialPaymentDate: {
      day: 14,
      month: 9,
      year: 2026,
    },
    firstMonthlyPaymentDate: {
      day: 28,
      month: 9,
      year: 2026,
    },
  });

  app.get("/", (_request, response) => {
    response.render("docs.njk");
  });
  app.get("/playground/", (_request, response) => {
    response.render("index.njk");
  });

  return app;
}
