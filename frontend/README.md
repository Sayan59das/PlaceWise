# PlaceWise frontend

The React frontend preserves the approved ink blue, white, and cool grey UI. Java handles all eligibility, ranking, validation, storage, imports, exports, and drive logic through the existing `/api` routes.

Build the complete application from the project root with `build.bat` (Windows) or `sh build.sh`. Add `test` to run the Java regression suite. These scripts install frontend dependencies when needed, build React, and package the compiled files into `target/placewise.jar`.

For frontend development, start the Java app on port 8080, then run these commands in this folder:

```text
npm ci
npm run dev
```

Vite proxies `/api` requests to Java. Use `npm run build` for a frontend production build; its output is `dist/`. The packaged application needs only Java at runtime.

`src/pages/` contains the React screens, `src/components.jsx` contains shared UI components, `src/api.js` calls Java, and `src/styles.css` contains the approved design. Fonts and their licenses are in `public/fonts/`. The existing Java and original web files remain in their original locations.

To run browser workflow checks against a fresh in-memory server, start `java -jar target/placewise.jar --no-db --web --port 8091` from the root, install the browser once with `npx playwright install chromium`, and run `npm run test:e2e` here. The checks use only this test server, import sample records, and write exports to its configured data directory. `PLACEWISE_URL` and `PLAYWRIGHT_CHROMIUM_EXECUTABLE` can override the test URL and browser path.
