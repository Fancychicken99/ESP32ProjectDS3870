# RSVP Reader web dashboard

From the repository root, use Node.js and pnpm to install dependencies and start the development server.

```powershell
pnpm install --dir web --frozen-lockfile
pnpm --dir web dev
```

Open the local URL printed by Vite. The landing-page reader is interactive.
The dashboard, shelf, leaderboard, and Friends page use signed-in account data.
Set `VITE_AUTH0_DOMAIN`, `VITE_AUTH0_CLIENT_ID`, and `VITE_AUTH0_AUDIENCE`
to the public dashboard application settings before building for GCP.
The web origin must serve the signed-in API under `/api/v1/`.

Run the TypeScript check and production build with:

```powershell
pnpm --dir web build
```

## Publish on GCP

The shared branding asset is `public/eyequeue-logo.png`, publicly served at
`https://eyequeue.duckdns.org/eyequeue-logo.png`. Use that direct HTTPS URL
for Auth0's logo setting. The site uses the same mark in its mastheads,
intro, favicon, Apple touch icon, and social preview metadata. Keep this
asset path stable when deploying future builds.

Deploy the authenticated reading and community API before publishing `web/dist/`.
Apply the username, friendship, and leaderboard opt-in migrations to the
target database. For each new table, give the API account only the operations
it uses. Community endpoints require an existing Auth0-to-reader mapping.
