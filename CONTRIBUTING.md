# Contributing to even-labs

Thanks for helping. This guide gets you from a fresh clone to a pull request.

## Ways to help

- **Report a bug:** open an issue with the part (plugin, AIO Bridge, aio-server, relay), its version, your phone model,
  what you did, what you expected and what happened. A glasses screenshot or `adb logcat` excerpt helps a lot.
- **Suggest a feature:** open an issue describing what you want to do on the glasses, not just the button you'd add.
- **Write a plugin or a module:** see [Add something new](#add-something-new).
- **Fix docs:** small README fixes can go straight to a pull request.

## Set up

| Part          | You need                                                                            |
| ------------- | ----------------------------------------------------------------------------------- |
| `plugins/*`   | Node.js 20+, `npm i -g @evenrealities/evenhub-cli @evenrealities/evenhub-simulator` |
| `aio-bridge/` | JDK 17, the Android SDK, an Android 8.0+ phone with USB debugging                   |
| `aio-server/` | Node.js 20+ (no npm dependencies)                                                   |
| `relay/`      | A Cloudflare account and `wrangler`, only if you deploy it                          |

You can work on a plugin without glasses: run it in the Even Hub simulator. Real hardware is needed for Bluetooth,
gestures timing and the R1 ring.

## Run the checks

Run the tests for every part you touched before you open a pull request:

```powershell
# a glasses plugin
cd plugins\<plugin>
npm test
npm run build        # type-checks with tsc, then bundles

# AIO Bridge
cd aio-bridge
.\gradlew.bat testDebugUnitTest assembleDebug

# aio-server
cd aio-server
npm test
```

## Code style

- **TypeScript:** formatted with [Prettier](https://prettier.io/), `printWidth` 110.
  Run `npx prettier --write src` before you commit.
- **Kotlin:** follow the existing code and the official Kotlin style (4-space indent).
- **Keep it small:** no new dependency for a few lines of code. aio-server stays dependency-free.
- **Design for the lenses:** the display is 576×288, green only, and read at a glance. Test every screen in the
  simulator.
- **Docs ship with the code:** a change in behaviour updates that part's README in the same pull request.

## Add something new

- **A glasses plugin:** copy the layout of an existing one in `plugins/` (Vite + TypeScript, `app.json`, `npm test`),
  and talk to the phone with [`aio-client.ts`](plugins/aio-client/README.md). Add store screenshots (576×288 simulator
  captures) in `screenshots/` and a README with Install, Use and Troubleshooting sections.
- **A hub module:** extend `AioModuleService` from [`aio-bridge/sdk/`](aio-bridge/README.md#add-your-own-module). The
  contract is section 2 of [`protocol/aio-1.md`](protocol/aio-1.md); [`samples/battery/`](aio-bridge/samples/battery)
  is a working example.
- **A protocol change:** update [`protocol/aio-1.md`](protocol/aio-1.md), its schemas and examples together, and keep
  older plugins working (add, don't rename).

For anything bigger than a bug fix, open an issue first so we can agree on the approach. Larger designs live in
[`docs/superpowers/specs/`](docs/superpowers/specs/).

## Commits and pull requests

- One topic per pull request, branched from `master`.
- Commit messages start with the part, then say what changed, in the present tense:

  ```text
  PC Stats: 4x4 grid layout on the phone page
  AIO Bridge: Signed in badge is green, Not signed in grey
  ```

- Bump the version (`app.json` / `package.json` for plugins, `app/build.gradle.kts` for AIO Bridge) when the change
  ships to users.
- In the pull request, say what changed, how you tested it (simulator or which phone and glasses), and add a screenshot
  for anything visible.

## Security

Don't open a public issue for a security problem (for example a way to call the hub without pairing). Report it
privately through [GitHub security advisories](https://github.com/sheriffMoose/even-labs/security/advisories/new).

## License

By contributing, you agree that your contributions are licensed under the [Apache License 2.0](LICENSE), the license
of this project.
