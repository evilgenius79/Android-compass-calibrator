# Compass Calibrator

A minimal Android app that does one thing: **calibrate your phone's compass** and show you the
accuracy before and after. No ads, no location permission, no clutter — just the magnetometer.

Built for tasks where heading actually matters, like aiming a TV antenna.

## Features

- **Live accuracy readout** — the Android magnetometer accuracy status
  (Unreliable / Low / Medium / High) shown as a color-coded badge at all times.
- **Guided calibration** — an animated figure-8 shows the motion; the accuracy badge updates
  live as you wave the phone, and calibration auto-completes once accuracy holds at HIGH
  for a few seconds.
- **Before → After comparison** — see exactly what the calibration accomplished.
- **Interference detection** — displays the measured magnetic field strength (Earth's field is
  ~25–65 µT); anything outside that range means nearby metal or electronics are skewing readings.
- **Antenna-aiming-friendly compass** — big degree readout with 16-point cardinal direction,
  plus a "hold the phone flat" warning when tilt would corrupt the heading.

Headings are **magnetic** (what the raw sensor reads). Antenna-pointing sites like
[antennaweb.org](https://www.antennaweb.org) give magnetic headings, so you can use the
number directly. If you have a *true* bearing instead, add your local
[magnetic declination](https://www.ngdc.noaa.gov/geomag/calculators/magcalc.shtml).

## Download the APK

Every push builds an APK via GitHub Actions:

1. Go to the **Actions** tab of this repo.
2. Open the latest **Build APK** run.
3. Download the **compass-calibrator-debug-apk** artifact (a zip containing `app-debug.apk`).
4. Copy it to your phone and install it (you'll need to allow "install unknown apps").

Tagging a commit `v*` (e.g. `v1.0`) also attaches the APK to a GitHub Release, which gives a
direct, non-zipped download link.

## How compass calibration works

Android continuously calibrates the magnetometer in the background — there is no API to
"trigger" calibration. What actually recalibrates it is **motion through varied orientations**:
the figure-8 wave lets the system observe the Earth's field from many angles and cancel out
the phone's own magnetic offsets (hard-iron distortion). This app guides that motion and gives
you the live feedback that stock Android hides.

Tips for best results:

- Calibrate **outdoors** or away from desks, cars, speakers, magnets, and chargers.
- Take off magnetic phone cases / mounts.
- When aiming the antenna, hold the phone **flat** and away from the antenna's own metal.

## Building locally

```sh
./gradlew assembleDebug
# output: app/build/outputs/apk/debug/app-debug.apk
```

Requires JDK 17+ and the Android SDK (compileSdk 35). Min supported Android version is 7.0
(API 24).
