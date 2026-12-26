<p align="center">
  <img src="artwork/adios.png" width="100%" alt="ADiOS. YouTube on your phone. Also on Fire TV.">
</p>

<p align="center">
  <a href="https://github.com/smartdevuk/ADiOS/releases/download/v1.6.1/ADiOS-1.6.1-arm64.apk"><img src="artwork/get-android.svg" width="380" alt="Download ADiOS 1.6.1 for Android phones"></a>
</p>

<p align="center">
  <a href="https://github.com/smartdevuk/ADiOS/releases/download/v1.6.1/ADiOS-1.6.1-arm64.apk">Phone APK 1.6.1</a> · <a href="#adios-tv-for-fire-tv-stick">Fire TV</a> · <a href="https://github.com/smartdevuk/ADiOS/releases">Releases</a>
</p>

**ADiOS is a YouTube player for Android phones.** Pinch to zoom in on small text, drag the timeline to find a chapter by name or tap Previous to play the last song again. You can watch without signing in.

## Install on your phone

1. [Download ADiOS 1.6.1](https://github.com/smartdevuk/ADiOS/releases/download/v1.6.1/ADiOS-1.6.1-arm64.apk) on a 64-bit ARM phone running Android 8.0 or newer.
2. Open the APK. If Android asks, give your browser or file manager permission to install the app.
3. Tap **Install** or **Update**. If you already have ADiOS, Watchamacallit 1.1 or PORT22 Video 1.0, install over it to keep your watch history, downloads and settings.

ADiOS can sit alongside the official YouTube app and Koda on the same phone. The phone app keeps the original signing key and application ID, `uk.smartdev.port22.video`.

## Watch and browse on the phone

| To | In the video player |
| --- | --- |
| Go back or forward | Tap the video to show **Previous** and **Next** beside Play. Previous plays the last video from the start. On the first video, it replays the current one. Next moves forward again after you go back. |
| Find a chapter | Drag the timeline. The name at your finger changes as you cross chapter boundaries, even on videos without preview images. Tap the chapter label to open the chapter list. |
| Switch to full screen | Tap the video to show the controls, then tap the bottom-right fullscreen button. Tap the same corner to return. |
| Look more closely | Pinch with two fingers to zoom from 1× to 8× on the watch page or in full screen. Drag with one finger to pan while enlarged. Pinch back to 1× or tap the reset control to restore the framing. |
| Speed through a section | Hold the video for 2× playback, then release to return to your previous speed. |

On Video Home, scroll vertically through the feed and swipe horizontally within a shelf to browse its videos. The Shorts shelf opens a vertical swipe player. You can change both Shorts and autoplay in Settings. The phone app also includes Koda’s music player, local subscriptions, playlists and downloads.

Next and autoplay follow your queue first. For a standalone video, ADiOS looks for YouTube’s Up next pick among the ordinary video recommendations. It also uses related videos and already-loaded suggestions from your personal Home or subscription feed. It skips promotional placements and screens for obvious sales pitches and unrelated crypto videos. If there is no suitable choice, playback stops. You can still press Next with autoplay turned off.

If you previously customised the centre buttons, open **Settings → Customization → Video player → Centre buttons**. Choose **Prev / next** or **Both** to show the video navigation controls. Double-tapping either side of the video still seeks within it.

## Sign in to YouTube on the phone

The profile avatar opens sign-in. Complete Google’s prompt, then return to the sign-in window so YouTube can finish establishing the session. If an unsupported-page message appears after approval, tap **Return to YouTube**. Signing in gives you access to your account’s subscriptions and personal feed. With watch history enabled in both the app and your YouTube account, plays can contribute to future recommendations.

**Staying signed in.** ADiOS remembers your YouTube account when you close the phone app or restart your phone. There is no inactivity timeout. The app checks the saved session when you return and keeps it through temporary connection problems. If Google revokes the session or asks you to verify your account, you may need to sign in again. To disconnect an account yourself, open the profile switcher and tap the bin next to that profile. Confirm **Sign out** for the last profile or **Remove** if you have several.

Google handles the account page inside the app’s sign-in window. The window displays the current hostname and restricts navigation to supported Google and YouTube destinations. The app stores the resulting YouTube session encrypted on your device and clears the sign-in window’s temporary browser data when you close it. Google can require another verification step or decline embedded sign-in. You can continue browsing and playing videos signed out.

ADiOS uses unofficial YouTube interfaces. The order of recommendations and availability of account features can differ from the official YouTube app.

## ADiOS TV for Fire TV Stick

Want to watch on a bigger screen? [ADiOS TV 1.2.1](https://github.com/smartdevuk/ADiOS/releases/download/v1.5.1/ADiOS-TV-1.2.1.apk) is an optional app for Android-based Fire TV Sticks. Use the Fire TV remote or [link your phone](#watch-on-tv-from-your-phone) to control playback from the usual phone player.

<a href="https://github.com/smartdevuk/ADiOS/releases/download/v1.5.1/ADiOS-TV-1.2.1.apk"><img src="artwork/get-fire-tv.svg" width="295" alt="Download ADiOS TV 1.2.1 for Fire TV Stick"></a>

Check **Settings → My Fire TV → About** on the stick. The TV APK requires Fire OS 6 or later on 32-bit and 64-bit ARM. Sticks running Vega OS require a different app format.

If the installer reports a package error, download the TV APK again using the link above. Check that the file is named `ADiOS-TV-1.2.1.apk`. The phone APK requires a newer version of Android.

Open the TV APK on your stick with your usual sideloading app. You can also install it from a computer with Android platform tools. Enable ADB debugging on the stick, connect to its IP address, accept the on-screen prompt and run the install command in the directory containing the APK. [Amazon’s ADB instructions](https://developer.amazon.com/docs/fire-tv/connecting-adb-to-device)

```sh
adb connect FIRE_TV_IP:5555
adb install -r ADiOS-TV-1.2.1.apk
```

Launch **ADiOS TV** from your apps. This edition works signed out. Channels you follow and your watch history are saved on the TV. Home uses local watch history to suggest videos after you start watching.

| Remote | Action |
| --- | --- |
| Direction ring | Move one video at a time. Left from the first column opens the menu. Right opens the highlighted section and restores your place. |
| Select on Search | Open the TV keyboard. To return to existing results without typing, press Right on Search instead. |
| Select | Play the highlighted video. On the picture, press Select to pause or resume. |
| Menu on a video card | Play the video or follow its channel. Find new uploads in **Following**. |
| Left or Right on the picture | Seek 10 seconds. Hold to move faster and release to play from the highlighted time. |
| Down during playback | Open the control row. Move left or right to Previous, Next, captions, chapters or settings. Press Up to return to the timeline. |
| Menu during playback | Change quality, speed or autoplay. |
| Back | Dismiss the current panel or controls, then return to the selected video in the grid. From the grid, Back opens the menu. Back from the Home menu exits. |

### If a video will not start on the stick

When YouTube refuses the normal stream with HTTP 403, ADiOS TV tries the same video’s HLS playlist once if YouTube supplied one. This keeps your position. If playback still fails, use the remote to choose an option.

- **Play here with YouTube** opens YouTube’s embedded player inside ADiOS TV. Select pauses or resumes. Left and Right seek ten seconds. Back returns to the options. YouTube may show ads or restrict embedding. The embedded player requires a working system WebView.
- **Open in YouTube** sends the watch link to a compatible app or browser on the stick. Use this if YouTube asks you to sign in.
- **Retry in ADiOS** requests the stream again. If the TV reports a rate limit, wait a few minutes first.

## Watch on TV from your phone

With **ADiOS 1.6.1** on your phone, tap the TV icon on Video Home to open **Where to watch**. Choose a saved TV or **This phone**. Switching screens keeps your pairings. The TV you had saved before updating is already in the list.

### Add a TV once

1. Open **ADiOS TV 1.2.1** on the Fire TV Stick. On the TV, press Left from the first column and choose **Link phone**.
2. On the phone, tap the TV icon and choose **Link TV** or **Add another TV**. Select the TV or enter the address it shows. Give it a name such as **Living room** or **Bedroom**.
3. Enter the six-digit code shown on the TV and tap **Link TV** within two minutes. Repeat for each additional TV.

### Switch rooms

Open ADiOS TV on the screen you want to watch. Tap the TV icon on the phone and select the room. If the new TV cannot be reached, your current screen stays selected. Pause, resume, seek or choose another video on your phone as usual. Audio moves to the TV once it is ready. To return to local playback, select **This phone** or press Back on the TV during linked playback.

Tap **⋮** next to a TV to rename it, use its remote controls or forget just that TV. **Forget TV** removes its pairing from the phone. To start over with a new code, choose **Link phone → Unlink phone** on that TV.

Both devices need to be on the same trusted home network and able to reach each other over local IPv4. Guest Wi-Fi may isolate devices. If a TV changes address, open **Where to watch** to rediscover it. If discovery is unavailable, use **⋮ → Change TV address** and enter the address shown under **Link phone**. ADiOS verifies the saved TV before accepting the new address.

The phone supplies the selected video and audio to the TV over the paired, encrypted local connection. The TV does not need a second YouTube session for that video. The link shares neither the phone screen nor account cookies. Phone playback must be working first. A video that YouTube refuses on the phone cannot be relayed. Live broadcasts, manifest-only streams, the dedicated Shorts player and local files are outside linked playback.

The TV buffers about 2.5 seconds of media before starting and aims for 3.5 seconds after a stall. It corrects small timing differences gradually. Delayed phone updates no longer trigger a backward seek.

## App updates

ADiOS 1.5 and TV 1.2 or later can update in the app. For earlier versions, install the APKs above once. The phone checks GitHub when you open Home, unless Local Only is enabled. The TV checks when you open the app. Each edition looks for its own latest stable APK, including when both are published together. On the phone you can also use **Settings → About → Check for updates**.

Choose **Update** to download the APK. ADiOS checks the file size, GitHub checksum when available, package name, version and signing identity before handing it to the system installer. Android or Fire OS may ask you to allow installation from ADiOS. If installation is unavailable on your device, the direct APK links above still work.

## Build from source

Install JDK 21 and Android SDK Platform 37. Set `ANDROID_HOME` to your SDK directory, or set `sdk.dir` in a local `local.properties`. Install the platform through Android Studio or the Android command-line tools. The SDK Manager package ID is `platforms;android-37.0`. The first build downloads Gradle and dependencies.

```sh
git clone https://github.com/smartdevuk/ADiOS.git
cd ADiOS
./gradlew :app:assembleDebug
```

Debug APKs appear in `app/build/outputs/apk/debug/`. A debug installation has its own application ID and can run alongside the release. On Windows use `gradlew.bat`.

For the TV edition, add `-PadiosTv=true` to the same Gradle commands. It uses the launcher and manifest in `app/src/tv`, the shared repositories and player, and the package `uk.smartdev.adios.tv`. Run `./gradlew -PadiosTv=true :app:testDebugUnitTest` for the shared and TV tests. The signed TV build uses `./gradlew -PadiosTv=true :app:assembleRelease` with the credentials below and produces `app/build/tv/outputs/apk/release/app-release.apk`.

To build a release with your own signing key, supply these environment variables to Gradle and run `./gradlew :app:assembleRelease`.

| Variable | Value |
| --- | --- |
| `PORT22_KEYSTORE` | Absolute path to your keystore |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Signing key alias |
| `KEY_PASSWORD` | Signing key password |

Release APKs appear in `app/build/outputs/apk/release/`. The arm64 variant is `app-arm64-v8a-release.apk`. Keep your keystore for future updates to builds you distribute. Android requires the same signing identity to install over an existing app.

## Credits and licence

ADiOS is a modified version of **Koda 5.4** by **Ivorisnoob and contributors**, based on commit `5a6176ffc1c5c3f4965b6f7d5210d3e43b659630`. This fork adds the video-first defaults, TV interface, phone remote, account navigation and video controls. [Original Koda source at that commit](https://github.com/Ivorisnoob/Koda/tree/5a6176ffc1c5c3f4965b6f7d5210d3e43b659630)

ADiOS and Koda are distributed under the GNU General Public License v3.0. Dependency licences are also available in the app’s About screen. [Licence](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md)

[Report an ADiOS issue](https://github.com/smartdevuk/ADiOS/issues) · [Contributing](CONTRIBUTING.md) · [Security reports](SECURITY.md)
