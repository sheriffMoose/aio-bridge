# Battery Status: G2 and R1 levels over Bluetooth — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Battery Status asks the G2 and the R1 for their battery over Bluetooth when someone looks, and stops reading the Even app's notification.

**Architecture:** A pure `EvenWire` builds the two requests and parses the two replies (unit-tested with the spike's captured bytes). `EvenBle` opens a short-lived GATT client on each device's existing link, sends one request, waits up to 1.5 s, closes, and caches the answer for 1 min (served up to 10 min old). `BatteryStatusModule`, the widget and `MainActivity` read `EvenBle`; `EvenNotification` is deleted.

**Tech Stack:** Kotlin, Android BLE (`BluetoothGatt`), protobuf-javalite (already in `app/build.gradle.kts`), JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-20-battery-ble-levels-design.md`

## Global Constraints

- Ask only on demand; no background polling. A fresh answer is one under 60 000 ms old; an answer under 600 000 ms old may be served when an ask times out; older means no level.
- Wait at most 1500 ms for an ask.
- Never write a CCCD on the ring; only `setCharacteristicNotification(bae80013, true)`. On the G2, `setCharacteristicNotification(…5402, true)` only (the Even app already enabled notifications on the shared link).
- Send only the two read requests below; nothing else is written to either device.
- No fallback to the Even notification.
- All paths below are relative to `aio-bridge/`. Build/test with `JAVA_HOME=C:/develop/tools/jdk17`, `ANDROID_HOME=C:/develop/tools/android-sdk`.

## Review Focus

1. Ask while a device isn't connected (glasses in the case, ring off the finger): no exception, no level, gauge hidden — Task 2 test `askWithNoDevicesReturnsNothing`.
2. Two readers ask at once (plugin RPC + widget): one Bluetooth ask, both get its answer — Task 2 test `concurrentAsksShareOne`.
3. A reply that isn't ours (the Even app's own settings reply, other ring frames): ignored — Task 1 tests `g2ReplyWithOtherMagicIsIgnored`, `ringFrameWithOtherSerialIsIgnored`.
4. Callers on the main thread (Bluetooth broadcast receiver, activity render) must not block — Task 3 uses `EvenBle.cached()` there; Task 3 test `devicesFromCacheDoesNotAsk`.
5. Nearby devices permission revoked: `EvenBle` returns nothing instead of throwing `SecurityException` — Task 2 test `askWithoutPermissionReturnsNothing`.

---

### Task 1: EvenWire — request bytes and reply parsing

**Files:**
- Create: `app/src/main/proto/even_battery.proto`
- Create: `app/src/main/java/com/mosherif/aiobridge/battery/EvenWire.kt`
- Test: `app/src/test/java/com/mosherif/aiobridge/battery/EvenWireTest.kt`

**Interfaces:**
- Produces:
  - `data class EvenLevel(val percent: Int, val charging: Boolean)`
  - `object EvenWire { fun g2Request(seq: Int, magic: Int): ByteArray; fun g2Reply(frame: ByteArray, magic: Int): EvenLevel?; fun ringRequest(serial: Int): ByteArray; fun ringReply(frame: ByteArray, serial: Int): EvenLevel?; val G2_WRITE: UUID; val G2_NOTIFY: UUID; val RING_WRITE: UUID; val RING_NOTIFY: UUID }`

- [ ] **Step 1: Write the proto** `even_battery.proto` with `option java_package = "com.mosherif.aiobridge.battery.proto"; option java_multiple_files = true;`, messages `DeviceReceiveRequestFromAPP { uint32 settingInfoType = 1; uint32 battery = 12; uint32 chargingStatus = 13; }` and `G2SettingPackage { uint32 commandId = 1; uint32 magicRandom = 2; DeviceReceiveRequestFromAPP deviceReceiveRequestFromApp = 4; }`. Header comment: from github.com/Commute773/g2-r1-re-tools-and-guide `proto/g2/g2_setting.proto` (MIT), only the fields read.

- [ ] **Step 2: Write the failing tests** in `EvenWireTest`:

```kotlin
private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

@Test fun g2RequestMatchesSpike() =
    assertArrayEquals(hex("aa21c70a0101092008021077220208011f02"), EvenWire.g2Request(seq = 0xC7, magic = 0x77))

@Test fun g2ReplyFromSpike() = assertEquals(EvenLevel(85, false), EvenWire.g2Reply(hex(G2_REPLY), magic = 0x77))

@Test fun g2ReplyWithOtherMagicIsIgnored() = assertNull(EvenWire.g2Reply(hex(G2_REPLY), magic = 0x78))

@Test fun g2ReplyWithBadCrcIsIgnored() = assertNull(EvenWire.g2Reply(hex(G2_REPLY.dropLast(2) + "00"), magic = 0x77))

@Test fun ringRequestMatchesSpike() =
    assertArrayEquals(hex("00f6efb6786401645e7a0000010c005a72"), EvenWire.ringRequest(serial = 0x7A5E))

@Test fun ringReplyFromSpike() = assertEquals(EvenLevel(96, false), EvenWire.ringReply(hex(RING_REPLY), serial = 0x7A5E))

@Test fun ringChargingStates() {
    // state byte (payload[1]): 1 charging, 2 not, 3 full → charging = state == 1
    assertEquals(true, EvenWire.ringReply(ringReplyWithState(1), 0x7A5E)?.charging)
    assertEquals(false, EvenWire.ringReply(ringReplyWithState(3), 0x7A5E)?.charging)
}

@Test fun ringFrameWithOtherSerialIsIgnored() = assertNull(EvenWire.ringReply(hex(RING_REPLY), serial = 0x7A5F))

@Test fun ringStatusPingIsIgnored() = assertNull(EvenWire.ringReply(hex("0038cbb20964036452000209001200e87f7073276b0000"), 0x7A5E))

companion object {
    const val G2_REPLY = "aa12732f010109000802107722270801100f180c20022a08322e352e302e31343208322e352e302e31343801500158016055900101bc88"
    const val RING_REPLY = "006b87e9d26401645e7a0300011300cb2460020100000000"
}
```

`ringReplyWithState(s)` is a test helper that builds a reply with `EvenWire`'s own checksum helpers exposed as `internal fun ringFrame(model: ByteArray): ByteArray` (model with CRC-16 filled, wrapped in a fragment).

- [ ] **Step 3: Run** `./gradlew :app:testDebugUnitTest --tests '*EvenWireTest'` — expected: FAIL, `EvenWire` unresolved.

- [ ] **Step 4: Implement `EvenWire`** with the spec's values:
  - G2 frame: `aa 21 seq len 01 01 09 20` + payload + CRC-16/CCITT-FALSE (poly 0x1021, init 0xFFFF) of the payload, little-endian; `len` = payload + 2. Payload = `G2SettingPackage{commandId=2, magicRandom=magic, deviceReceiveRequestFromApp{settingInfoType=1}}`.
  - G2 reply: `frame[0]==0xAA`, `frame[1]==0x12`, single fragment (`frame[4]==1`), `frame[6]==0x09`, CRC matches, parse `frame[8 until size-2]`, require `commandId==2 && magicRandom==magic`; `EvenLevel(battery, chargingStatus != 0)`; percent outside 0..100 → null.
  - Ring request: model `64 01 64 serialLo serialHi 00 00 01 0c 00 crcLo crcHi`, CRC-16/MODBUS (poly 0xA001 reflected, init 0xFFFF) over the model with bytes 10–11 as zero; fragment = `00` + CRC-32 (poly 0x1EDC6F41, init 0, MSB-first, no final xor) of the model, little-endian, + model.
  - Ring reply: size ≥ 19, `frame[0]==0`, fragment CRC-32 matches, model `[0]==0x64 [1]==1 [5]==3 [6]==0 [7]==1`, serial matches, model CRC matches; `EvenLevel(payload[0], payload[1]==1)`.
  - UUIDs: G2 `00002760-08c2-11e1-9073-0e8ac72e5401` / `…5402`; ring `bae80012-4f05-4503-8e65-3af1f7329d1f` / `bae80013-…`.

- [ ] **Step 5: Run** the same command — expected: PASS (9 tests).

- [ ] **Step 6: Commit** `git commit -m "battery: EvenWire builds the G2 and R1 battery requests and parses their replies" -- <the three files>`

### Task 2: EvenBle — ask on demand, cache, notify

**Files:**
- Create: `app/src/main/java/com/mosherif/aiobridge/battery/EvenBle.kt`
- Test: `app/src/test/java/com/mosherif/aiobridge/battery/EvenBleTest.kt`

**Interfaces:**
- Consumes: Task 1's `EvenWire`, `EvenLevel`.
- Produces:
  - `data class EvenLevels(val g2: EvenLevel?, val ring: EvenLevel?)`
  - `class EvenBle(private val ask: (timeoutMs: Long) -> EvenLevels, private val clock: () -> Long = System::currentTimeMillis)` with `fun fresh(): EvenLevels` (blocks ≤ 1500 ms; asks when the last answer is ≥ 60 000 ms old; concurrent callers share one ask), `fun cached(): EvenLevels` (never blocks; answers < 600 000 ms old, else nulls; if stale, starts `fresh()` on a background thread), `var onChange: (() -> Unit)?` (called when a new answer differs from the last).
  - `companion object { fun forDevice(context: Context): EvenBle }` — wires `ask` to `gattAsk(context, timeoutMs)`.
  - Each device's level is cached on its own: an ask that gets the G2 but not the ring keeps the ring's previous answer within the 10-min window.

- [ ] **Step 1: Write the failing tests** (fake `ask`, fake clock):
  - `askWithNoDevicesReturnsNothing`: ask returns `EvenLevels(null, null)` → `fresh() == EvenLevels(null, null)`, no exception.
  - `freshAsksOncePerMinute`: two `fresh()` 30 s apart → ask called once; at +61 s → twice.
  - `timedOutAskServesRecentAnswer`: first ask gives `EvenLevels(EvenLevel(85,false), EvenLevel(96,false))`; at +5 min ask gives nulls → `fresh().g2 == EvenLevel(85,false)`; at +11 min with nulls → `fresh() == EvenLevels(null, null)`.
  - `concurrentAsksShareOne`: ask sleeps 200 ms; two threads call `fresh()` → ask called once, both get the same result.
  - `cachedNeverBlocks`: ask sleeps 1000 ms; `cached()` returns in < 50 ms.
  - `onChangeOnlyWhenDifferent`: same answer twice → `onChange` called once (first answer); new percent → twice.
  - `askWithoutPermissionReturnsNothing`: ask throws `SecurityException` → `fresh() == EvenLevels(null, null)`.

- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*EvenBleTest'` — expected: FAIL, unresolved.

- [ ] **Step 3: Implement `EvenBle`** (cache, single-flight with a lock, `onChange`), then `private fun gattAsk(context: Context, timeoutMs: Long): EvenLevels`:
  - bonded devices: G2 arms match `Regex("""G\d+_\d+_[LR]_""", IGNORE_CASE)`, ring matches `"EVEN R1_"`; skip any not connected (`isConnected` via reflection, as `MainActivity.devices()` does).
  - per device: `connectGatt(context, false, cb, TRANSPORT_LE)` → `discoverServices()` → `setCharacteristicNotification(notifyChar, true)` → write the request with `WRITE_TYPE_NO_RESPONSE` → complete on the first frame `EvenWire.g2Reply`/`ringReply` accepts → `disconnect(); close()` in `finally`; a `CountDownLatch` bounds the whole ask by `timeoutMs`.
  - G2: write to the right arm (`_R_`), it answered every spike run; listen on both arms.
  - Vary ids per ask: G2 `seq` and `magic` from `0xC0..0xEF` and `0x1000..0x1FFF`; ring serial from `0x7A00..0x7AFF` (outside the Even app's ranges seen in the spike).

- [ ] **Step 4: Run** the same command — expected: PASS (7 tests).

- [ ] **Step 5: Commit** `git commit -m "battery: EvenBle asks the G2 and R1 for their battery on demand, cached for a minute" -- <the two files>`

### Task 3: Battery Status, widget and app read EvenBle; the notification route goes

**Files:**
- Modify: `app/src/main/java/com/mosherif/aiobridge/battery/BatteryStatusModule.kt`
- Modify: `app/src/main/java/com/mosherif/aiobridge/core/BridgeService.kt` (drop `EvenNotification.rebind(app)`, line 46)
- Modify: `app/src/main/java/com/mosherif/aiobridge/MainActivity.kt` (lines 316, 335, 470–477)
- Modify: `app/src/main/AndroidManifest.xml` (remove the `EvenNotification$Listener` service and its comment, lines 40–48)
- Delete: `app/src/main/java/com/mosherif/aiobridge/battery/EvenNotification.kt`, `app/src/test/java/com/mosherif/aiobridge/battery/EvenNotificationTest.kt`
- Test: `app/src/test/java/com/mosherif/aiobridge/battery/BatteryStatusTest.kt`

**Interfaces:**
- Consumes: Task 2's `EvenBle`, `EvenLevels`, `EvenBle.forDevice(context)`.
- Produces: `BatteryStatusModule(context: Context, even: EvenBle = EvenBle.forDevice(context))`, `val even: EvenBle` (read by `MainActivity` through the hub's battery module or `Bridge`), `internal fun ringGadget(levels: EvenLevels): List<Gadget>`.

- [ ] **Step 1: Write the failing tests** in `BatteryStatusTest`:
  - `ringFromEvenBle`: `ringGadget(EvenLevels(null, EvenLevel(96, false))) == listOf(Gadget("Even R1", "ring", 96))`.
  - `noRingWithoutAnswer`: `ringGadget(EvenLevels(EvenLevel(85, false), null)).isEmpty()`.
  - `devicesFromCacheDoesNotAsk`: covered by Task 2's `cachedNeverBlocks`; here assert the broadcast-receiver path calls `even.cached()` by constructing the module's ring list through `ringGadget(even.cached())` with an `EvenBle` whose `ask` fails the test if called synchronously.

- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*BatteryStatusTest'` — expected: FAIL, `ringGadget` unresolved.

- [ ] **Step 3: Change `BatteryStatusModule`**:
  - `devices()` takes the ring from `ringGadget(levels)`; RPC `call("devices")` and `widget()` use `even.fresh()`; the Bluetooth broadcast receiver uses `even.cached()`.
  - `widget()`: `glasses = levels.g2?.percent` (no `reports.latest("g2")`); keep the `reports` parameter only if something else uses it, otherwise drop it and update `BridgeService` line 45.
  - `init`: `even.onChange = { runCatching { devices(cachedOnly = true) }.onSuccess { sink?.invoke("devices_changed", it) } }`; `WatchBattery.onChange` points at the same lambda.
  - Update the class KDoc: the glasses' and ring's levels come from asking them over Bluetooth.

- [ ] **Step 4: Change `MainActivity`**: line 316 → `cell.ring.level = levels.<g2|ring>?.percent?.takeIf { on != false }` with `levels = battery.even.cached()`; "Charging" when that level's `charging` is true (instead of `report?.charging`); re-render on `even.onChange` (post to the main thread). Remove `EvenNotification.allowed(this)` from the render key (line 335) and the notification-access button (lines 470–477). Battery panel text → "Shares this phone's battery, and your earbuds' and watch's, with the glasses. Your glasses' and ring's batteries are read over Bluetooth."

- [ ] **Step 5: Delete** `EvenNotification.kt`, `EvenNotificationTest.kt`, the manifest service and `BridgeService`'s rebind line.

- [ ] **Step 6: Run** `./gradlew :app:assembleDebug :app:testDebugUnitTest` — expected: BUILD SUCCESSFUL, all tests pass, and `grep -rn EvenNotification app/src` prints nothing.

- [ ] **Step 7: Commit** `git commit -m "battery: G2 and R1 levels from EvenBle in Battery Status, the widget and the app; Even notification reading removed" -- <the files>`

### Task 4: Verify on the phone

**Files:** none.

- [ ] **Step 1:** `adb install -r app/build/outputs/apk/debug/app-debug.apk`, start `BridgeService`, open the app. Expected: the Even G2 and Ring gauges show percentages (G2 ≈ the Even app's value, ring ≈ 96%) within ~2 s, without opening the glasses plugin and without notification access.
- [ ] **Step 2:** `adb logcat` while the app is open for 2 minutes. Expected: no crash, at most one ask per minute, the ring's `ACL … LE:Y` still connected afterwards (`adb shell dumpsys bluetooth_manager | grep R1_`).
- [ ] **Step 3:** Put the glasses in the case (disconnected), reopen the app. Expected: the G2 gauge shows only the dimmed picture; no crash.
- [ ] **Step 4:** Ask Mostafa to open the dashboard widget on the glasses. Expected: G2 and R1 gauges with levels.
