# MiWhoop

Turn a Xiaomi Mi Smart Band into a recovery and training tracker, without the
subscription and without the cloud. MiWhoop talks to the band directly over
Bluetooth LE, keeps everything on your phone, and computes Whoop-style Recovery,
Strain and Sleep scores alongside a strength-training log.

> **Status: early.** The app builds and produces an APK, but it has not yet been
> run against real hardware. Nothing past compilation is verified. Expect the
> first real sync to turn up bugs.

## Supported bands

| | Mi Band 4 | Mi Band 5 | Mi Band 6 |
|---|---|---|---|
| Heart rate (background, 1 min) | yes | yes | yes |
| Steps, activity, sleep/wake | yes | yes | yes |
| Sleep stages (deep / REM) | **no** | yes | yes |
| Stress channel → HRV proxy | **no** | yes | yes |
| SpO2 | no | no | hardware yes, *not implemented* |

The band is detected automatically — the app identifies the model from its
Bluetooth advertisement, so you never pick it from a list.

## What these bands cannot do

Stated up front, because people arrive here comparing against a Whoop:

- **No RR intervals.** None of these bands expose beat-to-beat timing, so a true
  RMSSD HRV figure is impossible. What MiWhoop shows as an *HRV index* is derived
  from the band's own stress score (`100 − stress`), sampled over the last third
  of the night. It moves in the right direction against your own baseline. It is
  not a millisecond value and must not be compared with one from a chest strap.
- **No respiratory rate, no skin temperature.** Absent, not estimated.
- **No SpO2** except on the Band 6, where the sensor exists but the fetch is not
  yet implemented.
- **On a Band 4 there is no HRV term at all.** Recovery falls back to resting
  heart rate and sleep, and reports itself at reduced confidence rather than
  pretending otherwise.

MiWhoop tries never to invent a number it cannot measure. Where data is missing
it says so.

## Why the numbers are what they are

Every threshold, weight and curve in the app is documented in
[docs/evidence.md](docs/evidence.md) — the finding, the source, what MiWhoop does
with it, and how much confidence it deserves. Constants that are our own
judgement rather than a research finding are listed separately there, so nobody
mistakes one for the other.

If you change a constant, change its entry in that document too.

## How the scores work

- **Strain (0–21)** — Banister TRIMP accumulated per minute, mapped through a
  logarithmic curve, the same perceptual shape as a Borg scale.
- **Recovery (0–100)** — a weighted blend of HRV proxy (0.50), resting heart rate
  (0.25) and sleep performance (0.25), each scored against a 14-day baseline.
  Weights renormalise when an input is unavailable, so a missing channel does not
  drag the score toward the middle.
- **Sleep performance** — time asleep against a need built from your baseline,
  accrued debt, and the previous day's strain.

**Strain is a cardiovascular model and badly under-reports lifting.** A heavy
triple barely moves it. Resistance training is tracked separately as volume load
and weekly hard sets per muscle group — two load currencies, deliberately never
merged into one number.

## You need an auth key

MiWhoop cannot pair with a band by itself. These bands use `cryptFlags 0x80`,
which means the firmware never accepts a new key over the air — it only answers
an AES challenge signed with the key Zepp Life registered at pairing time.

So you must extract that key from your Zepp Life account and paste it into the
app once. There is no way around this.

**Your auth key is a secret.** It stays on your phone. Never paste it into an
issue, a pull request, a log, or a screenshot.

## Building

Requires JDK 17+ and the Android SDK (compileSdk 35).

```
./gradlew assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/`.

## Credits

The Huami/Xiaomi BLE protocol implemented here was derived by reading
[**Gadgetbridge**](https://codeberg.org/Freeyourgadget/Gadgetbridge) — the
service and characteristic UUIDs, the AES challenge/response handshake, the bulk
activity-replay protocol, the per-model sample layouts and the sleep-stage
thresholds all come from their work.

Gadgetbridge did the reverse-engineering. MiWhoop is an independent Kotlin
implementation of the same wire format, and is AGPL-3.0 in turn out of both
obligation and respect. If you want a mature, far broader device app, use
Gadgetbridge.

Not affiliated with, endorsed by, or connected to Xiaomi, Huami, or Zepp.

## Contributing

Good places to start:

- **SpO2 on the Mi Band 6** — the capability is declared but the fetch is
  unimplemented. Records are 30 bytes with a version prefix; fetch types are
  `SPO2_NORMAL (0x25)` and `SPO2_SLEEP (0x26)`.
- **The exercise library** — muscle-group mappings are what power weekly volume
  tracking, and the list is currently thin.
- **Testing against real hardware**, especially a Band 4 or 6.
- **The open items in [docs/evidence.md](docs/evidence.md)** — places where the
  code and the evidence currently disagree, each one self-contained.

## Licence

GNU Affero General Public License v3.0 or later. See [LICENSE](LICENSE).
