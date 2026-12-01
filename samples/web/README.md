# Remaply Maps web sample

A map with place search, and driving directions to the place you pick (or to a point you click),
using `@remaply/maps` from `../../web`.

```sh
cd ../../web && npm ci && npm run build   # the package, once and after changing it
cd ../samples/web
cp .env.example .env.local                # then set VITE_REMAPLY_API_KEY
npm install
npm run dev                               # http://localhost:5173
```

The key needs the `styles`, `tiles`, `search` and `routing` scopes, and `http://localhost:5173` in
its allowed origins (use a development key for that, not your production one).
