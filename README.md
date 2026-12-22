# meetopal

Anonymous one-to-one text chat with strangers. The name is provisional.

Start with [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md) for status, and [ARCHITECTURE.md](ARCHITECTURE.md) for how it works.

## Run it locally

You need Docker, JDK 25 and Node.js 24.

```bash
./dev
```

This starts PostgreSQL, the server and the web app. Open <http://localhost:5173>.

## Check it

```bash
cd server && ./mvnw verify
```

```bash
cd web && npm ci && npm run lint && npm test && npm run build
```

Browser journeys need the database running and the server built (`./mvnw package`):

```bash
cd web && npx playwright install chromium && npm run e2e
```

Fix formatting with `./mvnw spotless:apply` in `server/` and `npm run format` in `web/`.

## Layout

| Folder | Contents |
| --- | --- |
| `server/` | Spring Boot application |
| `web/` | React web app and browser journeys |
| `contract/` | Data shared by both, read by both test suites |
| `deploy/` | Container image and hosting configuration |
