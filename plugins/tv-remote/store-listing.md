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

**Release notes (en)**: First release: navigate, volume and power for Google TV from your G2.

## Privacy policy

TV Remote collects no personal data and sends nothing to the internet. It talks only to AIO Bridge on your own phone
(`http://127.0.0.1:8770`, the one `network` permission it requests). AIO Bridge talks only to your TV on your home
network. The pairing certificate stays on your phone; the access key AIO Bridge gives TV Remote is kept in the app's own
storage and can be revoked in AIO Bridge at any time. No analytics, no accounts, no third-party servers.

## Assets

- Icon: `icon.png` (24×24, Even Hub icon rules)
- Screenshots: `screenshots/*.png` (simulator captures); marketing mockups in `screenshots/ar/`
