# relay

<p align="center"><img src="../docs/assets/architecture-pc.svg" alt="AIO Bridge uploads widget data to the relay" width="70%"></p>

A tiny Cloudflare Worker that holds the **latest dashboard widget** for Battery Status.

Why it exists: Even Hub only accepts a trusted **HTTPS** address for a widget, and AIO Bridge on the phone is only at
`http://127.0.0.1:8770`. So AIO Bridge uploads the widget data here, and the Even app's widget reads it from here.

## How it works

```
AIO Bridge (phone) ──PUT /w/<kind>/<sha256(token)>──▶ relay (Durable Object) ◀──GET /w/<kind>?token=<token>── widget
```

1. A plugin pairs with AIO Bridge and gets a token (the same one it uses for calls).
2. AIO Bridge takes `sha256(token)` of each allowed plugin and `PUT`s that plugin's widget JSON under it: Battery Status
   about every minute (only when the data changed).
3. The widget `GET`s the same data with the plain token. The relay hashes it and reads that copy.

Code: [`src/index.js`](src/index.js). Config: [`wrangler.toml`](wrangler.toml) (Worker `aio-relay`, Durable Object
`Widget`, SQLite-backed).

## Endpoints

`<kind>` is `battery` (the only one AIO Bridge uses; the Worker still accepts `pcstats`, but nothing sends it since PC Stats 1.0.4). Responses carry `cache-control: no-store`.

| Request                        | Answer                                                                           |
| ------------------------------ | -------------------------------------------------------------------------------- |
| `PUT /w/<kind>/<64 hex chars>` | Stores the body (JSON, up to 200 000 characters). 204; 400 not JSON; 413 too big |
| `GET /w/<kind>?token=<token>`  | The stored JSON. 401 if the token isn't 64 hex characters; 404 if nothing stored |
| other paths                    | 404; other methods 405                                                           |

## Privacy

- It stores **one copy per plugin: the latest widget JSON** (the battery levels). Each upload replaces the last. No
  history, no logs of its own, no accounts.
- The key is `sha256(token)`. The relay never stores the token itself; it sees it only in the `GET`, to hash it.
- Whoever has the token (or its hash) can read that copy. The token is random and stays on your phone and in your
  plugin's storage.
- Known limit, noted in the code: anyone who knows a hash can overwrite that copy. Only the phone and the relay know it;
  a write secret can be added if it's ever abused.
- Revoking a plugin in AIO Bridge stops its uploads. The last copy stays in the relay.

## Deploy (once, or after a change)

You need a Cloudflare account and Node.

```powershell
cd relay
npx wrangler login
npx wrangler deploy
```

It prints the Worker's address (`https://aio-relay.<your-subdomain>.workers.dev`). The address
`https://aio-relay.mosherif-labs.workers.dev` is built into AIO Bridge (`WidgetRelay.kt`) and into the plugins'
`app.json` network whitelists. Deploying under another account means changing it in all of those and rebuilding.

Try it locally: `npx wrangler dev`.

## Troubleshooting

| Widget shows                        | Do this                                                                 |
| ----------------------------------- | ----------------------------------------------------------------------- |
| "open the app on the glasses first" | The widget has no token yet: open the plugin on the glasses once.       |
| "open AIO Bridge on your phone"     | Nothing uploaded yet: open AIO Bridge (phone online) and wait a minute. |
| Old data                            | The phone is offline or AIO Bridge was killed; open it again.           |

---

<sub>Part of <a href="../README.md">even-labs</a> · <a href="../LICENSE">Apache-2.0</a> · <a href="../CONTRIBUTING.md">Contributing</a></sub>
