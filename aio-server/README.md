# aio-server

<p align="center"><img src="../docs/assets/architecture-pc.svg" alt="AIO Bridge reaches aio-server on your PC over Tailscale" width="70%"></p>

The PC side of **PC Stats**: a small web service that samples your Windows PC and hands the numbers to AIO Bridge on
your phone, which shows them on the G2 glasses (see [plugins/pc-stats](../plugins/pc-stats/README.md)).

- Plain Node, no dependencies, one process. Port **18795** (set `PORT` to change it).
- Needs: Windows, Node 24, and an NVIDIA GPU for the GPU numbers. The phone reaches it over Tailscale.
- Anything it can't read comes back as `null` and shows as `--` on the glasses.

## What it reads

| Metrics                                  | From                                                                       |
| ---------------------------------------- | -------------------------------------------------------------------------- |
| `cpu_pct`, `ram_pct`, `ram_gb`           | Windows (Node's `os` module)                                               |
| `cpu_temp`                               | HWiNFO "Gadget" registry export: the **CPU Package** sensor                |
| `cpu_w`                                  | `typeperf` on the Energy Meter counter `rapl_package0_pkg`                 |
| `gpu_pct`, `gpu_temp`, `gpu_w`, `vram_*` | `nvidia-smi`                                                               |
| `fps`                                    | PresentMon console, expected at `C:\Tools\PresentMon\PresentMon.exe`       |
| `ping_ms`                                | `ping.exe` to one host (default `www.google.com`, the phone can change it) |

Samplers run only while something is polling: they stop 10 s after the last request. A value older than 3 s is reported
as `null`. The server keeps the last 60 samples per metric for the sparklines.

## Set up (once)

1. Install Node 24. In this folder run `node server.js` once. It creates `token.txt` (git-ignored) with a random token
   and starts listening. Stop it with Ctrl+C.
2. Keep it running with pm2. FPS needs admin rights (or your user in **Performance Log Users**), so use an **admin**
   PowerShell:

   ```powershell
   pm2 start server.js --name aio-server
   pm2 save
   ```

3. CPU temperature: run **HWiNFO** in **Sensors-only** mode with **Auto Start**. In its sensor settings turn on **Enable
   reporting to Gadget** for **DTS → CPU Package**.
4. FPS: put the PresentMon 2.6.1 console build at `C:\Tools\PresentMon\PresentMon.exe`. FPS shows only while a game is
   in front.
5. Pair the phone (see Pairing): start aio-server with `AIO_TAILNET=1`, then in AIO Bridge → **PC Stats** tap **Pair**
   next to your PC. Or **Scan QR code** from `http://127.0.0.1:18795/pair`, or **Enter manually**: server
   `http://<PC Tailscale IP>:18795` and the contents of `token.txt`.

## Pairing

- **`AIO_TAILNET=1`**: aio-server looks at your Tailscale devices and offers itself to your Android phones (port 8772
  on the phone, over Tailscale), so the PC shows up in AIO Bridge with a **Pair** button. Nothing is saved on the phone
  until you tap it. Under pm2, set it in the shell and run
  `pm2 restart aio-server --update-env`.
- **QR code**: `http://127.0.0.1:18795/pair` shows a QR for AIO Bridge → PC Stats → **Scan QR code**. Only the PC
  itself gets this page; any other caller gets 403.
- **Refusals**: with `AIO_TAILNET=1`, aio-server answers only your Android devices on the tailnet (127.0.0.1 is always
  allowed); anyone else gets 403 `not your device`. The log line `tailnet: refused <ip>` means a caller that isn't one of
  your Android devices was turned away (logged at most once an hour per address). If Tailscale can't be read it logs
  `tailnet: unavailable, token only` and falls back to the token alone.
- Pairing never switches the PC Stats panel on or off. **Forget** in the panel unpairs.

## API

One endpoint. Every request needs `Authorization: Bearer <token.txt contents>`.

```powershell
curl.exe -H "Authorization: Bearer <token>" "http://localhost:18795/v1/metrics?ping=www.cloudflare.com"
```

| Request                       | Answer                                                                       |
| ----------------------------- | ---------------------------------------------------------------------------- |
| `GET /v1/metrics[?ping=host]` | `{ts, values: {<metric>: number or null}, history: {<metric>: [60 values]}}` |
| wrong or missing token        | 401 `{"error":"unauthorized"}`                                               |
| `GET /pair` (this PC only)    | The pairing QR page; 403 `{"error":"not your device"}` from anywhere else    |
| anything else                 | 404 `{"error":"not found"}`                                                  |

`ping` is a host name or IPv4 (letters, digits, dots and dashes, not starting with a dash). Anything else is ignored.
Changing it clears the PING history.

## Troubleshooting

| You see                         | Do this                                                                                   |
| ------------------------------- | ----------------------------------------------------------------------------------------- |
| PC Stats says "PC offline"      | `pm2 ls` shows `aio-server`? Tailscale up on both? Address and token in AIO Bridge match? |
| `tailnet: refused <ip>` in the log | That caller isn't one of your Android devices on Tailscale. Expected for strangers; if it is your phone, check it is signed in to the same tailnet. |
| `cpu_temp` is `null`            | Start HWiNFO (Sensors-only) with Gadget reporting on for CPU Package.                     |
| `fps` is `null`                 | Run under an admin pm2, check the PresentMon path, and have a game in front.              |
| `gpu_*` and `vram_*` are `null` | `nvidia-smi` must work in a terminal. NVIDIA GPUs only.                                   |
| `cpu_w` is `null`               | The `\Energy Meter(rapl_package0_pkg)\Power` counter isn't on this PC.                    |

## Develop

```powershell
npm test
npm start
```

`npm test` runs `node --test` over `test/`. Code: `server.js` (HTTP and token check), `lib/metrics.js` (samplers), `lib/pair.js` and `lib/tailnet.js` (pairing).

---

<sub>Part of <a href="../README.md">even-labs</a> · <a href="../LICENSE">Apache-2.0</a> · <a href="../CONTRIBUTING.md">Contributing</a></sub>
