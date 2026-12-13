# Ouie Screens — Android TV app

## Debug build

```sh
./gradlew :app:assembleDebug
```

Debug builds (`app.ouie.screens.debug`) are signed with the local Android debug
keystore, as Gradle does by default.

## Release build

Every APK installed on the fleet must be signed by the same key, or Android
refuses the update and the TV has to be uninstalled and re-paired. Release
builds are therefore signed only with the Ouie Screens release key, which is
kept in custody outside this repository. Never commit the keystore, its
password, or a file containing either: this repository is public.

The build reads four values, each from the Gradle property of that name, else
the environment variable of that name:

| Name | Value |
| --- | --- |
| `SCREENS_RELEASE_STORE_FILE` | absolute path to the release keystore (`.p12`) |
| `SCREENS_RELEASE_STORE_PASSWORD` | keystore password |
| `SCREENS_RELEASE_KEY_ALIAS` | key alias inside the keystore |
| `SCREENS_RELEASE_KEY_PASSWORD` | key password |

If any is unset, `assembleRelease` / `bundleRelease` fail at
`:app:checkReleaseSigning` and name the missing values. There is no fallback to
the debug keystore.

Prefer environment variables over `-P` flags so the passwords stay out of the
process list and shell history:

```sh
export SCREENS_RELEASE_STORE_FILE=/path/to/ouie-screens-release.p12
export SCREENS_RELEASE_KEY_ALIAS=<alias>
export SCREENS_RELEASE_STORE_PASSWORD="$(cat /path/to/store-and-key.pass)"
export SCREENS_RELEASE_KEY_PASSWORD="$SCREENS_RELEASE_STORE_PASSWORD"
./gradlew :app:assembleRelease
```

The signed APK is `app/build/outputs/apk/release/app-release.apk`. Check the
signer before shipping it:

```sh
"$ANDROID_HOME"/build-tools/<version>/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

Delete any extracted copy of the keystore and password file when done.

The build also needs `app/google-services.json` (gitignored). The compiled
screens API base is set with `-PSCREENS_COMPILED_API_BASE_URL`; see
`app/build.gradle.kts`.
