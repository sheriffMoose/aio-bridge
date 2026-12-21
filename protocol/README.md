# protocol

<p align="center"><img src="../docs/assets/architecture-protocol.svg" alt="Plugins in the Even app call AIO Bridge over aio/1" width="70%"></p>

**aio/1**, the protocol between Even Hub plugins, AIO Bridge and module apps on an Android phone. JSON-RPC 2.0 for every
message, OpenRPC 1.3 for each module's description.

| Path                                                                       | What it is                                                                                                                                                 |
| -------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------- |
| [aio-1.md](aio-1.md)                                                       | The spec: plugin side (transport, auth, events, errors), module side (Android contract, manifest, lifecycle), versioning.                                  |
| [schemas/rpc.schema.json](schemas/rpc.schema.json)                         | JSON Schema for the JSON-RPC messages.                                                                                                                     |
| [schemas/module-manifest.schema.json](schemas/module-manifest.schema.json) | JSON Schema a module's `res/raw/aio_module.json` must pass.                                                                                                |
| [examples/](examples/)                                                     | A real exchange as numbered request/response files: pair, call, invalid params, events, not authorised. `module-manifest.battery.json` is a full manifest. |

## Read it by job

- **Calling the phone from a plugin:** spec section 1, and the one-file client
  [plugins/aio-client](../plugins/aio-client/README.md).
- **Writing a module:** spec section 2, the SDK in `aio-bridge/sdk/`, and the example app in
  [aio-bridge/samples/battery](../aio-bridge/samples/battery).
- **Seeing what a phone offers:** call `rpc.discover`.

The hub that implements it is [AIO Bridge](../aio-bridge/README.md): one endpoint, `POST http://127.0.0.1:8770/rpc`.

---

<sub>Part of <a href="../README.md">even-labs</a> · <a href="../LICENSE">Apache-2.0</a> · <a href="../CONTRIBUTING.md">Contributing</a></sub>
