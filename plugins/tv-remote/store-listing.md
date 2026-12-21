# Even Hub store listing (draft)

**Name** (≤ 20): TV Remote

**Tagline** (≤ 50): Control your Google TV from your glasses

**Description** (≤ 2000):

Navigate your Chromecast with Google TV without reaching for the remote. Swipe on the temple to move, tap for OK,
hold to switch modes, double tap to exit.

- Four modes, switched by holding: left/right, up/down, volume, and buttons
- Buttons: power, back, home, mute, reconnect and disconnect
- A round D-pad and a hint line show what each gesture does right now
- The TV name and a live dot show the connection the moment it changes
- Works with any Google TV or Android TV that the Google Home app can control

Needs the free AIO Bridge app on your Android phone. It pairs with your TV once (you type the code shown on the TV) and
then runs in the background. The first time you open TV Remote, tap Allow on your phone.

**Changelog 1.0.0** (≤ 500): First release.

**Changelog 1.0.2** (≤ 500): The phone page shows the glasses gestures with icons.

**Changelog 1.0.3** (≤ 500): The phone page lists your TVs: pair new ones, switch between paired TVs with Connect (no code), forget any of them, or pair by IP address. Switching needs AIO Bridge 1.0.4.

**Changelog 1.0.4** (≤ 500): The TV list lines up with the page; Pair buttons are blue and line up with the IP box, apart from the green Connect; the phone page no longer zooms.

**Changelog 1.0.5** (≤ 500): The phone page drops the "Connected to" line: the TV list shows which TV is connected.

**Release notes (en)**: First release: navigate, volume and power for Google TV from your G2.

## Privacy policy

TV Remote collects no personal data and sends nothing to the internet. It talks only to AIO Bridge on your own phone
(`http://127.0.0.1:8770`, the one `network` permission it requests). AIO Bridge talks only to your TV on your home
network. The pairing certificate stays on your phone; the access key AIO Bridge gives TV Remote is kept in the app's own
storage and can be revoked in AIO Bridge at any time. No analytics, no accounts, no third-party servers.

## Terms and conditions

TV Remote is free and provided as is, without warranty of any kind. It needs the AIO Bridge app on an Android phone and
a Google TV or Android TV on the same Wi-Fi. The developer is not liable for any loss or damage from using the app.
These terms may change with future versions; continuing to use the app means you accept the current terms. Questions:
contact the developer through the Even Hub store page.

## Store review answers

- Permissions: Local network only; Other: "Talks to the AIO Bridge app on this phone (127.0.0.1:8770), which sends the
  keys to your TV"
- Data collection: none (no location, no AI)
- Third-party services: leave empty (listing AIO Bridge there makes the generated policy say data is shared)
- AIO Bridge link: https://github.com/sheriffMoose/even-labs/releases/latest

## Assets

- Cover: `screenshots/0-cover.png` (576×288, transparent)
- Icon: `icon.png` (24×24, Even Hub icon rules)
- Screenshots for the store: `screenshots/1-*.png` to `4-*.png` (simulator captures, 576×288, transparent); marketing mockups in `screenshots/ar/`
