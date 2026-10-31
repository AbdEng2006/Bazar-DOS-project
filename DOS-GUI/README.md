# Bazar.com GUI

Optional Next.js presentation application for DOS Lab 1. The current foundation
contains a Bazar.com placeholder page and page metadata. Search, book details,
purchases, and backend integration are not implemented.

The GUI does not replace the required Java frontend service. The three required
Docker containers are for the backend services; this GUI runs locally on the host.

## Prerequisites

- Node.js 24.x (verified with 24.15.0)
- npm 11.x (verified with 11.12.1)

Stack: Next.js 16.4.3, React 19.3.0, TypeScript, Tailwind CSS 4, ESLint,
and App Router. Source code is in `src/`; the `@/` alias refers to `src/`.

## Install and run

From the repository root:

```powershell
cd DOS-GUI
npm ci
npm run dev
```

`npm ci` installs the exact dependency versions from `package-lock.json`.
Open http://localhost:3000, or the local URL printed if that port is occupied.
Stop the server with Ctrl+C. Use localhost when accessing the GUI on the same
machine; other hostnames may require explicit `allowedDevOrigins` configuration.

## Validation and production

Inside DOS-GUI:

```powershell
npm run lint
npm run build
npm run start
```

Run `start` only after a successful build. Stop the development server before
building, and free its port before starting production. The scaffold uses
`next/font/google`; a clean build may need internet access to download fonts.

## Dependency audit

```powershell
npm audit
npm audit --omit=dev
```

Audit results on 2026-10-31:

- Full dependency tree: 16 moderate findings in the ESLint development-tool chain,
  originating from the minimatch denial-of-service advisory GHSA-g3hv-75wg-m249.
- Production dependencies (`--omit=dev`): zero reported vulnerabilities.
- No high or critical findings were reported.

Suggested forced fixes included downgrading ESLint and eslint-config-next to old
major versions, so they were not applied. Review compatible upstream fixes before
changing dependencies; do not apply `npm audit fix --force` blindly.
Audit results can change as new advisories are published.

## Main files

- `src/app/page.tsx`: placeholder landing page.
- `src/app/layout.tsx`: shared layout and page metadata.
- `src/app/globals.css`: global styles and Tailwind setup.
- `public/`: static assets.
- `AGENTS.md`: coding-agent instructions, including reading bundled Next.js docs.

The lint and production build checks passed on 2026-10-31.
