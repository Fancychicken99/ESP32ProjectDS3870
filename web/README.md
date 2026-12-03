# RSVP Reader web dashboard

From the repository root, use Node.js and pnpm to install dependencies and start the development server.

```powershell
pnpm install --dir web --frozen-lockfile
pnpm --dir web dev
```

Open the local URL printed by Vite. Try the RSVP demo on the landing page, then select **Open dashboard**. The dashboard uses the [shared reading sync example](../docs/examples/reading-sync.json). It should show *The Lantern Trail* at 100%, marked **Finished**, with **2 min active reading**.

Run the TypeScript check and production build with:

```powershell
pnpm --dir web build
```

## Publish the demo on GitHub Pages

Add `docs/examples/`, `web/`, and `.github/workflows/deploy-pages.yml` to the team repository. After the changes reach the default branch, a maintainer can select **GitHub Actions** under **Settings → Pages → Build and deployment → Source**.

Open **Actions → Deploy dashboard to GitHub Pages → Run workflow** and select the default branch. The successful deployment displays the public URL. The workflow builds the dashboard from the shared sample and publishes `web/dist/`. The demo uses sample data and does not require MariaDB credentials.
