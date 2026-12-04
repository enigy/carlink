# Carlink

The Carlink app makes the Apple Carplay experience on a 2023+ Chevy Silverado or GMC Sierra functionally similar to the native Android Auto (AA) experience.  It enables you to have a full screen Carplay experience, with HUD features that previously were only AA capable.  In addition to enabling these features, this app enhances the HUD by allowing you to customize many of the HUD settings to your preference.

It also has a Media side pane that is much more functional and appealing than the Carplay NowPlaying Widget.  This media side pane also includes the ability to display lyrics, for those trips that your passengers need assistance with! ;)

**NOTE**: this Carlink is the successor to [Carlink-legacy](https://github.com/enigy/Carlink-legacy) (formerly Carlink2) app, which is a fork of lvalen91's Carlink app (https://github.com/lvalen91/carlink), which stays on stock/v5 Carlinkit adapter firmware and is unchanged by this project.

**Media Pane Enabled:**

![Media pane](docs/readme/media-pane.png)

**Lyrics Enabled:**

![Lyrics in the media pane](docs/readme/lyrics.png)

## How it works

It runs on GM's AAOS head unit (GM Info 3.7) with a Carlinkit CPC200-CCPA adapter, powered by **lvalen91's open OCBM stack** instead of stock Carlinkit firmware.

![How Carlink works: iPhone to every screen](docs/readme/how-it-works.svg)

The iPhone talks to the adapter wirelessly, and the adapter plugs into the head unit's USB port. Carlink reaches the adapter over the **Wi-Fi link**, where the adapter and the head unit both join a hotspot, or the head unit joins the adapter's own Wi-Fi, the one the iPhone uses for CarPlay ([The Wi-Fi link](#the-wi-fi-link)); over **USB direct**, where Carlink opens the adapter itself once you allow it in Android's USB prompt; or through the optional, sideloaded **USB bridge**, which gets the adapter's USB permission silently and relays the raw stream to Carlink over a socket. The Wi-Fi link is set up once over USB, then needs no USB but the adapter's power, and no bridge. Carlink renders CarPlay, runs the media card and feeds GM's Templates Host, which draws the cluster and HUD; the turn icons there need the bridge ([What the USB bridge adds](#what-the-usb-bridge-adds)).

## Your Carplay, upgraded

Carplay can now run fullscreen on your GM AAOS headunit.  No more 8 in box limitation for Carplay, or having to dodge the AAOS navigation and notification bars.  You get full screen access to Carplay, the way Apple meant it to be!

In addition, you now have the capability of adding a media pane on the side, similar to Android Auto.  This new media pane offers much more than the stock GM side pane, and also allows you to show lyrics, outside temperature, and more.

<img src="docs/readme/side-pane.png" alt="The media side pane" width="336">

## Your cluster and HUD, upgraded

Turn on **Settings › Cluster & HUD › Directions on cluster** and CarPlay's route lands on GM's driver display: turn card, distance, road and lanes, drawn by GM itself. The turn icons need the USB bridge ([What the USB bridge adds](#what-the-usb-bridge-adds)).

GM's native Carplay experience strips lane guidance from the vehicle's Cluster and HUD screens.  But with Carlink, we can deliver this capability to the Cluster and HUD

Picture from a live HUD navigation session:

> <img src="docs/readme/hud-live.jpg" alt="The HUD during a live navigation session" width="336">

### Turn icons that match the road

Every icon is drawn from the junction Apple sends with the maneuver, at the real exit angle: sharp turns look sharp, slight turns look slight. Side roads are left out, so the arrow fills the icon. Roundabouts keep their ring and exit. No junction data? Each maneuver type falls back to its own fixed icon.

### Lane guidance

Know your lane before the exit. **Settings › Cluster & HUD › Lane guidance**, kept for each iPhone:

| Setting | Factory setting | What it does |
| --- | --- | --- |
| Ask iPhone for lanes | On | Asks the iPhone for lane guidance from the next connection (Reset connection applies it now). Turns itself off if the iPhone refuses. Needs an adapter built with the lane guidance change. |
| Lanes in the turn icon | Off | Off; Arrow over lanes (the turn arrow on top, the lanes beneath); or Lanes only. |
| Separate lane strip for GM | On | Sends the lanes to GM's own lane area under the turn. |
| Lanes to be in | White | White, red, amber, green, cyan or magenta. |

Settings also shows the last lanes the iPhone sent, or why none have arrived.

The lane strip is always 6:1. GM fits it into a lane area at most 74 dp tall (the Car App Library's 500 × 74 dp box), and a calibration card in the lane area showed 6:1 is the widest shape that keeps that height. The lanes share the full width, each arrow centered and widened to fill its lane, so turns read wider than they are tall.

> ![Settings › Cluster & HUD › Lane guidance](docs/readme/settings-lane-guidance.png)

### Turn alert

Get a heads-up before your turn. **Settings › Cluster & HUD › Turn alert** (off by factory setting, kept for each iPhone) flashes the turn icon between its normal frame and a colored one as you close in on the next turn or exit. The faster you go, the earlier it starts:

| Start alerting | Up to 35 mph | 36–59 mph | 60–69 mph | 70 mph and up |
| --- | --- | --- | --- | --- |
| Earlier | 1,000 ft | 2,000 ft | 3,000 ft | 5,200 ft |
| Standard | 500 ft | 1,000 ft | 1,500 ft | 2,600 ft |
| Later | 300 ft | 600 ft | 900 ft | 1,560 ft |

Carlink can read the truck's speed, so make it yours:

- **Flash speed:** one flash every 1.5, 1 or 0.5 seconds.
- **Inlay color:** red, amber, green, cyan or magenta.
- **Style:** Inlay colors the inside of the arrow; Outline adds a colored edge too.
- **Solid for the last 3 seconds:** holds the colored frame just before the turn.

Nothing flashes when you're stopped, on straight-ahead or follow-the-road steps, or on arrival.

> ![Settings › Cluster & HUD › Turn alert](docs/readme/settings-turn-alert.png)

## A tour of the new Settings page:

One screen runs the whole show now. Categories sit on the left, each with a live summary, and the one you pick opens on the right. It follows the head unit's light or dark theme.

### Settings for each iPhone

Each iPhone brings its own settings, keeping its own **Directions on cluster**, **Lane guidance**, **Turn alert** and **Limit features while driving**. Settings shows the iPhone connected now, or the last one that connected. Display mode, driver's seat, loading screen, calls, phones and logs stay shared by everyone.

A new iPhone starts from the factory settings: directions on, lane guidance on, turn alert off, CarPlay limited while driving. While parked, the bar at the top of Cluster lets you switch to another iPhone's settings to change them, copy one iPhone's settings to another, or reset an iPhone to factory settings. While driving, Settings shows only the iPhone in use.

> ![Settings for each iPhone](docs/readme/settings-iphone-1.png)

> ![Another iPhone's settings](docs/readme/settings-iphone-2.png)

### Phones

The connected phone, with **Settings** and **Forget**; your other known phones and the USB port; the order the adapter calls paired phones in when the vehicle starts; and **Add phone**. **Connect** calls a paired phone now; on adapter firmware that supports it, it also switches away from a phone connected over Wi-Fi. Once a phone is paired, a new one can pair only while Add phone holds the adapter's Bluetooth pairing open, for 2 minutes. Forgetting a phone also deletes its settings.

> ![Settings › Phones](docs/readme/settings-phones.png)

### Display

Display mode, the loading screen photo, the driver's seat, and **Limit features while driving**: when it's on, CarPlay hides its keyboard and shortens lists, and the music card hides its lyrics, while the truck moves. Turning it off asks you to accept that you are responsible for using those features safely.

> <img src="docs/readme/settings-display-1.png" alt="Settings › Display" width="49%"> <img src="docs/readme/settings-display-2.png" alt="Display mode" width="49%"> <img src="docs/readme/settings-display-3.png" alt="Loading screen" width="49%"> <img src="docs/readme/settings-display-4.png" alt="Driver's seat and driving limits" width="49%">

### Cluster & HUD

**Directions on cluster**, **Reconnect cluster**, the **Turn alert** with a live preview of the flash, and **Lane guidance**.

> ![Settings › Cluster & HUD › Turn alert](docs/readme/settings-turn-alert.png)

> ![Settings › Cluster & HUD › Lane guidance](docs/readme/settings-lane-guidance.png)

### Calls

The call microphone, the call audio buffer, and echo and voice tests.

> ![Settings › Calls](docs/readme/settings-calls.png)

### Adapter Config

**Connect time** says how long CarPlay took from the display coming on to the picture, over your last 20 wakes. On an adapter newly converted to OCBM, stock CarPlay stays as its fallback until you tap **Remove stock CarPlay**, which asks first; after that, the USB stick from the install holds the way back. **Adapter connection** picks how Carlink reaches the adapter: **Wi-Fi** (the Wi-Fi link: **Wi-Fi link** picks **Hotspot** or **Adapter's Wi-Fi**, and the rows below it set that up; see [The Wi-Fi link](#the-wi-fi-link)), **USB direct** (Carlink opens the adapter itself, once you allow USB access when Android asks) or **USB bridge**, the default (through the bridge; with no bridge installed, Carlink opens the adapter itself, as USB direct does). While connected, the line under the choice says which of these the session actually uses, and why it isn't Wi-Fi when you chose Wi-Fi; with Wi-Fi chosen but not set up on this head unit, it says so, and that Carlink uses USB for the set-up meanwhile, which Android may ask you to allow. The bridge is optional with every choice; without it the cluster and HUD show no turn icons ([What the USB bridge adds](#what-the-usb-bridge-adds)). Under **USB bridge**: the bridge's version, and **Let other apps use the adapter** ([Using the USB bridge from another app](#using-the-usb-bridge-from-another-app)).

### Bridge Config

Listed right under Adapter Config, only while **Let other apps use the adapter** is on (Adapter Config › USB bridge): who has the adapter, with **Take back**; the apps you approved, with **Hand over** and **Remove**; the apps asking for access, with **Approve** and **Dismiss**; and turning other apps' access off. See [Using the USB bridge from another app](#using-the-usb-bridge-from-another-app).

### About

The app version and the privacy policy's address (with Open, for a head unit that has a web browser). Under them, the adapter: its name and mode, how the session reaches it while connected (over Wi-Fi, over USB through the bridge, or USB direct, and why not over Wi-Fi when you chose it), its health (Bluetooth, Wi-Fi, CarPlay and firmware) and its technical status line for bug reports. Beside them, lyrics: **Look up lyrics** (on by default; off, no song name ever leaves the head unit and the music card has no lyrics), where the lyrics come from ([LRCLIB](https://lrclib.net), free and crowd-sourced), how many songs' lyrics the head unit keeps and the space they take (kept until they fill 100 MB, then the least played go first), and **Clear** to delete them.

### Troubleshoot

Fixes run from least to most disruptive, and each one that interrupts CarPlay asks first:

1. Reset video
2. Restart wireless
3. Reset connection
4. Reboot adapter
5. Disconnect adapter

Below them are the logs:

- **Detailed logging**
- **Record drive logs:** writes the app's and the adapter's logs to `Downloads/Carlink` as you drive, and keeps them 7 days.
- **Copy logs to USB** (parked only)
- **Save logs:** saved logs hide phone names and Bluetooth addresses.

## Install

<a id="install-in-four-steps"></a>

First, the adapter needs lvalen91's OCBM userspace, installed per his documentation (`ocbm/docs/ops/`); the Wi-Fi link needs OCBM 3.0.0 or newer on it ([Updating the adapter](#updating-the-adapter)). Then install Carlink3 from Google Play. That is all Carlink needs: it opens the adapter itself over USB direct, or reaches it over the Wi-Fi link.

- **Wi-Fi, with nothing to sideload:** the first set-up runs over USB direct, where you allow USB access when Android asks; from then on Carlink reaches the adapter over Wi-Fi, with no USB. See [Install for Wi-Fi](#install-for-wi-fi).
- **The USB bridge, optional:** a small app sideloaded from a USB drive, for turn icons on the cluster and HUD and the rest of [What the USB bridge adds](#what-the-usb-bridge-adds). It works on its own or beside the Wi-Fi link. See [Install the USB bridge](#install-the-usb-bridge-optional).

### Install for Wi-Fi

While parked, with the adapter plugged into the head unit's USB port:

1. Install Carlink3 from Google Play, and open it.
2. When Android asks whether Carlink may use the adapter, allow it. While Android asks, Carlink's connecting screen says "Allow USB access for the adapter when asked". Carlink then connects over USB direct, and CarPlay starts. If Carlink shows **USB bridge not installed** instead, the bridge is optional: unplug and replug the adapter to be asked again.
3. Open **Settings › Adapter Config**, and under **Adapter connection** choose **Wi-Fi**. The line under it says "Wi-Fi isn't set up on this head unit yet — connected over USB (direct). Pick a Wi-Fi link below, then set it up."
4. Under **Wi-Fi link**, choose **Hotspot** or **Adapter's Wi-Fi** ([Hotspot or the adapter's Wi-Fi](#hotspot-or-the-adapters-wi-fi)), then set it up: [Set up with a hotspot](#set-up-with-a-hotspot) or [Set up on the adapter's Wi-Fi](#set-up-on-the-adapters-wi-fi).
5. Once the adapter has taken the set-up, Carlink restarts CarPlay on the Wi-Fi link by itself ([After a Wi-Fi set-up](#after-a-wi-fi-set-up)). From then on it reaches the adapter over Wi-Fi with no USB, so Android has nothing more to ask.

The owner's truck went this way on 3 December 2026, with Carlink 3.37 and **USB direct** chosen: Android asked once, at the first USB direct connection, the Wi-Fi link was set up over that connection, and CarPlay then ran over Wi-Fi with no more prompts. That is one vehicle. Android keeps an OK only until the adapter is replugged or restarts, so it can ask again whenever Carlink goes back to USB without the bridge ([When Android asks again](#when-android-asks-again)); and a head unit that never shows the prompt, or doesn't let Carlink open the adapter, needs the bridge for the first set-up.

### Install the USB bridge (optional)

1. Install Carlink3 from Google Play.
2. Copy [`app/carlink_bridge.apk`](app/carlink_bridge.apk) (Carlink USB Bridge 1.0.9) to a USB drive. It is also attached to the 2.24 release as [`carlink_bridge-1.0.9.apk`](https://github.com/enigy/carlink/releases/download/v224/carlink_bridge-1.0.9.apk). SHA-256: `3b9bbd18466da0d3b894a9914e55d7606b8fb7bf272f6680061b108122a4c6ee`
3. While parked, open Carlink. It shows **USB bridge not installed** with an **Open Files** button that opens the head unit's hidden Files app. Insert the USB drive, open the drive and tap the APK. If asked, allow Files to install apps.
4. When the install finishes, tap the Carlink notification (or press Home and open Carlink).

Until the bridge is installed, Carlink opens the adapter itself, so with the adapter plugged in, Android's USB prompt can come up in the panel's place. Decline it to get the panel. Allowing it runs CarPlay over USB direct without the bridge, and the panel then comes back only when a later prompt is declined or goes unanswered. Once the bridge is installed, Android may ask once more, for the bridge, about an adapter that was already plugged in: allow it.

### What the USB bridge adds

Carlink runs without the bridge, over the Wi-Fi link or USB direct. The bridge adds:

- **Turn icons on the cluster and HUD**, and with them the lanes drawn in the turn icon and the turn alert's flash. GM's Templates Host passes those images to the cluster through a content provider that it never registers itself and that Google Play doesn't let the Play app declare, so the bridge declares it; without the bridge the cluster and HUD show no turn icons.
- **USB without asking.** Android gives the bridge the adapter silently each time it plugs in; an adapter that was plugged in while the head unit started gets a one-tap prompt instead.
- **USB when Wi-Fi isn't there.** With the Wi-Fi link set up, Carlink falls back to USB through the bridge when the hotspot is off or the adapter isn't found on Wi-Fi. Without the bridge it keeps waiting for Wi-Fi ([Wi-Fi first, then USB](#wi-fi-first-then-usb)).
- **Converting a stock Carlinkit adapter** to OCBM from Carlink, with the USB stick that goes with it.
- **Other apps using the adapter**, when you allow it ([Using the USB bridge from another app](#using-the-usb-bridge-from-another-app)).

### About the bridge

The bridge uses the same package name as Carlink-legacy's (`android.car.usb.handler`, the name GM's head unit hands USB devices to) and answers only Carlink, so installing it replaces Carlink-legacy's bridge. From 1.0.4 it answers only a Carlink signed by this project (the Play app-signing or upload certificate, pinned in `bridge/build.gradle.kts`), or one installed by the Play Store. 1.0.6 adds a second way to open a device, for the USB stick a stock adapter shares while Carlink converts it; Carlink's connection to the adapter is unchanged, so 1.0.5 still works for everything else. 1.0.7 gives each open a handle of its own that says why it ended, and 1.0.8 adds the owner's opt-in for other apps (off by default; [Using the USB bridge from another app](#using-the-usb-bridge-from-another-app)). Carlink 2.20 still works with 1.0.6, without Bridge Config. 1.0.9 updates itself: from Carlink 2.24, when a newer bridge is pinned, Settings › Adapter Config › USB bridge offers Update while parked, so later bridges need no USB drive.

### Using the USB bridge from another app

From bridge 1.0.8 you may let another app use the adapter, for a tool of your own or a bench probe. It's off by default, and while it's off the bridge answers only Carlink, as before.

1. While parked, open Settings › Adapter Config and turn on **Let other apps use the adapter**. Read the warning: an app you approve can control the adapter while it has it, including its root console, its Apple authentication chip, installing software on it, and touch input to your iPhone.
2. Open the other app and let it connect to the bridge. The bridge refuses it, and Carlink lists it under Settings › **Bridge Config** › Asking for access, with its package, signing certificate and installer.
3. **Approve** it while parked. An approval is for that package signed by that key. If the app is later signed by another key, it has to ask again, and Carlink marks the request in red.
4. **Hand over** the adapter while parked. CarPlay stops, and the app gets the adapter until you **Take back** (in Settings, or on Carlink's connecting screen; this works while driving), until Carlink opens the adapter itself, or until the app has had no session for a minute. Then Carlink connects again by itself.

An approved app gets the adapter only (Carlinkit's USB ids 1314:2d00, 1314:1520 and 1314:1521), only through a session handle (`openSession`), and a short status line. Carlink's own calls stay Carlink's. **Remove** ends an app's access; turning the switch off removes every approval and request. Approvals count only while the installed Carlink passes the bridge's pin. App developers: see `bridge-api/` (`ICarlinkBridge.aidl`, `BridgeContract.ACCESS_API_VERSION`), and `tools/bridge-probe` for a working client.

### Check the download

| System | Command |
| --- | --- |
| macOS | `shasum -a 256 carlink_bridge.apk` |
| Linux | `sha256sum carlink_bridge.apk` |
| Windows PowerShell | `Get-FileHash carlink_bridge.apk -Algorithm SHA256` |

Each [GitHub Release](https://github.com/enigy/carlink/releases) also attaches the bridge as `carlink_bridge-<version>.apk`. The release workflow rebuilds it only when `bridge/` or `bridge-api/` changed since this file was last committed; otherwise it attaches this file. So the hash above holds until the next bridge change (1.0.9 was built by a Release run on its branch just before v224, which attaches it; v220 built 1.0.8; earlier releases' attachments have their own hashes). When the bridge changes, replace `app/carlink_bridge.apk` with the release's signed APK and update the version and SHA-256 above.

## The Wi-Fi link

Carlink can reach the adapter over Wi-Fi as well as USB. Over the Wi-Fi link, everything Carlink and the adapter exchange goes over Wi-Fi, encrypted, and the adapter's USB cable only gives it power, so no USB bridge is needed. It needs OCBM 3.0.0 or newer on the adapter, and its first set-up goes over USB: USB direct, where you allow USB access when Android asks, or the bridge ([The first set-up needs USB](#the-first-set-up-needs-usb); step by step, [Install for Wi-Fi](#install-for-wi-fi)). What the link keeps on the head unit, what it sends to the adapter and what its encryption covers are in [SECURITY.md](SECURITY.md#the-wi-fi-link).

### Hotspot or the adapter's Wi-Fi

Choose **Wi-Fi** under **Settings › Adapter Config › Adapter connection**, then one of two modes under **Wi-Fi link**. A new set-up picks neither for you:

- **Hotspot:** the adapter and the head unit both join a hotspot: a phone's, the vehicle's own, or another device's. The head unit keeps its internet, but the hotspot has to be on, and the adapter's one radio runs CarPlay's Wi-Fi on the hotspot's channel ([Hotspot and channels](#hotspot-and-channels)).
- **Adapter's Wi-Fi:** the head unit joins the adapter's own Wi-Fi, the one your iPhone uses for CarPlay. No hotspot needed, but the head unit has no internet over it.

So choose **Hotspot** if the head unit should keep its internet and a hotspot is on whenever you drive, and **Adapter's Wi-Fi** if not. Picking a mode sends nothing. Setting it up replaces the other mode's link, on the adapter and on this head unit; until then, Carlink keeps using the link it has.

### What it needs

- **OCBM 3.0.0 or newer on the adapter.** With older firmware Settings says "This adapter's firmware has no Wi-Fi link. Update it first." ([Updating the adapter](#updating-the-adapter)).
- **A way to the adapter for the set-up, while parked:** USB for the first set-up, USB direct or the bridge ([The first set-up needs USB](#the-first-set-up-needs-usb)), and the Wi-Fi link itself when you change modes later.
- **For Hotspot:** a hotspot with a password, secured with WPA2 (a mixed mode with WPA3 works too, WPA3 alone doesn't; the list says when the adapter can't join one), on a band the head unit can join. The device serving the hotspot sets its band. Where Android doesn't report 5 GHz on the head unit, the hotspot likely needs 2.4 GHz: on an iPhone, turn on **Settings › Personal Hotspot › Maximize Compatibility**. The adapter's radio has to be able to join a hotspot beside its own Wi-Fi; Settings says when it can't.
- **For Adapter's Wi-Fi:** a band the head unit can join, 2.4 GHz or 5 GHz.
- **Not the USB bridge.** Without it, the cluster and HUD show no turn icons, and Carlink has no USB to fall back to when Wi-Fi isn't there ([What the USB bridge adds](#what-the-usb-bridge-adds)).

### Set up with a hotspot

While parked, with Carlink connected to the adapter:

1. Turn the hotspot on, and join it in the car's Wi-Fi settings.
2. Under **Adapter connection** choose **Wi-Fi**, and under **Wi-Fi link** choose **Hotspot**.
3. On **Choose a network**, tap **Choose**. The dialog lists the Wi-Fi networks the adapter hears, with their bands and signal. Tap the hotspot, enter its Wi-Fi password, and tap **Send**. For a hotspot the list doesn't show, tap **Not listed? Type its name.** Only a hash of the password is sent, never the password itself.
4. The dialog says what happens next. Over a session on USB it says before **Send** that "CarPlay then restarts to use the Wi-Fi link.", and once the adapter has taken the hotspot, Carlink restarts CarPlay by itself, once, the way **Reset connection** does: "Sent. The adapter joins "…". Restarting CarPlay to use the Wi-Fi link." Tap **OK**: after about 20 seconds without CarPlay, Carlink connects over the hotspot. If the head unit isn't on the hotspot, the dialog says to join it in the car's Wi-Fi settings first, and CarPlay restarts once the head unit is on it. During a phone call nothing restarts: the session stays on USB, the dialog says "… This session stays on USB; Reset connection switches to Wi-Fi.", and **Reset connection** in **Settings › Troubleshoot** moves it when you choose ([After a Wi-Fi set-up](#after-a-wi-fi-set-up)).

Joining the hotspot in the car's Wi-Fi settings isn't enough by itself: the adapter learns the hotspot only from Carlink, sent once from this head unit. Once a hotspot is set up, **Choose** reads **Change**: it picks another hotspot, or sends this one again, with its new password if that changed.

A name picked from the list goes to the adapter exactly as the network has it. **Refresh** has the adapter scan again, and CarPlay may pause for a few seconds. Where the adapter is busy, Refresh scans anyway, except during a call; with an iPhone in CarPlay that restarts CarPlay, about 20 seconds without it.

### Set up on the adapter's Wi-Fi

While parked, with Carlink connected to the adapter:

1. Under **Adapter connection** choose **Wi-Fi**, and under **Wi-Fi link** choose **Adapter's Wi-Fi**.
2. Under **Adapter Wi-Fi band**, pick **2.4 GHz** or **5 GHz**, one the head unit can join. Neither is picked for you, and Settings says when Android doesn't report 5 GHz on the head unit.
3. On **Set up the adapter's Wi-Fi**, tap **Set up**. Carlink sends this head unit's key to the adapter, and shows the adapter's Wi-Fi name and password under **Join the adapter's Wi-Fi**.
4. Open the car's Wi-Fi settings (**Open Wi-Fi settings** goes there where the head unit lets it), join that network with that password, and come back to Carlink: it finds the adapter there by itself. The head unit has no internet over this network.
5. Over a session on USB, Carlink then restarts CarPlay by itself, once, the way **Reset connection** does, and connects over the adapter's Wi-Fi: right after **Set up** when the head unit is on that network already, otherwise once it has joined it. **Set up** says so before you tap it, "CarPlay then restarts to use the Wi-Fi link.", and the line under it says where the restart stands. During a phone call nothing restarts, and **Reset connection** moves the session to Wi-Fi when you choose ([After a Wi-Fi set-up](#after-a-wi-fi-set-up)).

The password shows only while parked. **Set up again** shows the name and password again, or moves the adapter's Wi-Fi to the other band once you pick it. A move asks first: the adapter restarts its Wi-Fi on the new band and your iPhone reconnects to it, and if this head unit can't reach the adapter on the new band within 3 minutes, the adapter goes back to the old one by itself. Over a session on USB, Carlink restarts CarPlay on the new band by itself, and the question says so. The first set-up keeps its band, with no going back.

### The first set-up needs USB

Set the Wi-Fi link up the first time while Carlink is connected to the adapter over USB. Without the bridge that is **USB direct**, whichever connection is chosen: Carlink opens the adapter itself once you allow USB access when Android asks ([Install for Wi-Fi](#install-for-wi-fi)). With the bridge installed, it is the bridge, unless **USB direct** is chosen. Choose **Wi-Fi** under **Adapter connection**, and follow [Set up with a hotspot](#set-up-with-a-hotspot) or [Set up on the adapter's Wi-Fi](#set-up-on-the-adapters-wi-fi). From then on Carlink reaches the adapter over Wi-Fi, and a change of mode goes over the Wi-Fi link itself; without the bridge, Carlink no longer opens the adapter over USB at all. With no connection to the adapter, either mode's set-up row says "Connect to the adapter first." A first set-up over the adapter's own set-up Wi-Fi, with no USB, isn't offered ([SECURITY.md](SECURITY.md#the-wi-fi-link)).

### When Android asks again

Without the bridge, Android asks you to allow USB access whenever Carlink opens the adapter over USB and holds no OK for it. Android keeps an OK only until the adapter is replugged or restarts, or the head unit restarts, so the prompt can come back each time Carlink goes back to USB:

- before the Wi-Fi link is set up, and after **Remove the Wi-Fi link**;
- when this head unit can no longer read its Wi-Fi key, until the set-up is done again;
- with **Wi-Fi** chosen again after **USB bridge** or **USB direct** while no session was up: Carlink sends the kept set-up over USB first ([Switching to USB and back](#switching-to-usb-and-back));
- with **USB direct** chosen, or **USB bridge** with no bridge installed.

Allow it each time. If you declined it, or it went unanswered, unplug and replug the adapter to be asked again; the connecting screen says so. With the Wi-Fi link set up and no bridge, Carlink never opens the adapter over USB, so Android doesn't ask. A head unit that never shows the prompt, or doesn't let Carlink open the adapter, needs the bridge.

### Which connection is in use

**Settings › About**, on the adapter's card, and the line under **Adapter connection** name the connection the session uses right now, never just the one chosen: "Connected over Wi-Fi (hotspot)", "Connected over Wi-Fi (adapter's Wi-Fi)", "Connected over USB (bridge)" or "Connected over USB (direct)". With no session they name none, and **Adapter connection** says how Carlink will reach the adapter instead, such as "Over the hotspot "…"."

With Wi-Fi chosen and the session on USB, the line also says why, and what gets Wi-Fi back:

| The line says | What gets Wi-Fi back |
| --- | --- |
| "this head unit wasn't on Wi-Fi", "this head unit wasn't on the hotspot" or "this head unit wasn't on the adapter's Wi-Fi" | Join the hotspot, or the adapter's Wi-Fi, in the car's Wi-Fi settings; then **Reset connection**. |
| "the adapter wasn't found on Wi-Fi", "the adapter didn't answer on Wi-Fi", "the adapter's Wi-Fi link was off: USB was used in this adapter start" or "this head unit couldn't read its Wi-Fi key just now" | **Reset connection**. |
| "the adapter refused this head unit's Wi-Fi key" or "this head unit can no longer read its Wi-Fi key" | Send the hotspot again, or tap **Set up again** for the adapter's Wi-Fi: Carlink then restarts CarPlay on the link by itself. |
| "Wi-Fi isn't set up on this head unit yet" | The set-up, above. |
| "Carlink sets Wi-Fi up again at the next connection" | Nothing: Carlink sends it by itself ([Switching to USB and back](#switching-to-usb-and-back)). |
| "Wi-Fi from the next connection" | After a set-up of yours, nothing: Carlink restarts CarPlay on the Wi-Fi link by itself, and the line says which network to join first when the head unit isn't on it yet. Otherwise, during a call or while not parked, **Reset connection** applies it now. |

### Wi-Fi first, then USB

With Wi-Fi chosen and set up, Carlink looks for the adapter on Wi-Fi first, counting afresh from each start: the display coming on, Carlink starting, the adapter plugging in, Wi-Fi chosen, **Reset connection**, **Reboot adapter**, a Wi-Fi link sent or removed, and a session ending. While it looks, the connecting screen says for what, and when USB is tried, such as "Waiting for the hotspot — USB in 40 s".

When the hotspot is off or out of reach, or the head unit isn't on the link's network, Carlink gives Wi-Fi a fair chance, then uses USB through the bridge: after 20 s of looking while the head unit is on the link's network (the hotspot, or the adapter's own Wi-Fi), or after 60 s in all. A head unit not on Wi-Fi yet is waited for, not counted as a miss. With no bridge installed, Carlink doesn't fall back to USB direct: it keeps waiting for Wi-Fi. For USB meanwhile, choose **USB direct** under **Adapter connection** and allow USB access if Android asks; choosing **Wi-Fi** again later sends the kept set-up back ([Switching to USB and back](#switching-to-usb-and-back)). Carlink never opens the adapter over USB in the first 15 s after it plugs in or powers up, since the first USB message keeps the adapter on USB for the rest of that start; and when the adapter is there but refuses Wi-Fi for that reason, Carlink takes USB at once instead of waiting.

A link that drops mid-drive, when the hotspot is turned off for example, is noticed within about 6 seconds, and Carlink starts again the same way. A session that went to USB stays on USB for the drive: Carlink doesn't restart CarPlay to move it. **Settings › About** and **Adapter connection** then say why it isn't on Wi-Fi, and **Reset connection** gets Wi-Fi back once the hotspot is there again.

### Reset connection

**Settings › Troubleshoot › Reset connection** ends the phone's session and the link to the adapter, waits for the adapter to finish ending it, and connects again: about 20 seconds without CarPlay. The new connection looks on Wi-Fi first, as every start does. After a session on USB, Carlink sends the adapter nothing over USB for 20 s, so the adapter can turn its Wi-Fi link back on; it does the same after **Close app** and when the display goes off. That makes Reset connection the way to move a session from USB to Wi-Fi. Carlink moves a running session by itself only right after a Wi-Fi set-up of yours, with this same reset ([After a Wi-Fi set-up](#after-a-wi-fi-set-up)).

### After a Wi-Fi set-up

When the adapter takes a Wi-Fi set-up of yours over a session on USB (a hotspot sent, the adapter's Wi-Fi set up or moved to the other band, or **Wi-Fi** chosen again with its set-up kept), Carlink runs **Reset connection** by itself, once, and CarPlay comes back on the Wi-Fi link. The set-up says so before you tap it, "CarPlay then restarts to use the Wi-Fi link.", and while it runs the line under the set-up says "Restarting CarPlay to use the Wi-Fi link." and the connecting screen shows the reset's steps. When the head unit isn't on the link's network yet, Carlink waits for you to join it in the car's Wi-Fi settings, for up to 10 minutes, and says so: "Join the hotspot in the car's Wi-Fi settings; CarPlay then restarts on the Wi-Fi link by itself." Where Carlink can't read the name of the head unit's Wi-Fi network (no location access), it can't tell which network that is, and restarts as soon as the head unit is on any Wi-Fi network.

Nothing restarts by itself during a phone call, while the vehicle isn't known to be parked, or while a reset is already running, and nothing is kept for later: the session stays on USB, the line says so and that Reset connection switches it to Wi-Fi, as before, and **Reset connection** moves it when you choose. The same words come back when the head unit hasn't joined the link's network within the 10 minutes. A set-up over the Wi-Fi link restarts nothing more: the adapter restarts that link itself, and Carlink reconnects. A set-up Carlink sends again by itself, at the start of a session, never restarts CarPlay. **Reset connection** works all along; while a reset runs, Carlink's or yours, its row waits for that one to finish.

### Switching to USB and back

Choosing **USB bridge** or **USB direct** under **Adapter connection** keeps the Wi-Fi set-up; without the bridge, both are USB direct, which Android may ask you to allow. Over the next session on USB, Carlink takes the link off the adapter, whose Wi-Fi goes back to how it was before the set-up, and keeps the set-up on this head unit. A session on the Wi-Fi link stays on it until the next connection, which is on USB.

Choose **Wi-Fi** again, and Carlink sends the kept set-up back to the adapter by itself, with no dialog, over the session on USB, then restarts CarPlay on it, once ([After a Wi-Fi set-up](#after-a-wi-fi-set-up)). With USB chosen, **Adapter connection** says so before you tap: "Choosing Wi-Fi sets the Wi-Fi link up again; CarPlay then restarts to use the Wi-Fi link." Until the adapter has taken it, the line says "Carlink sets Wi-Fi up again at the next connection"; then the line under the set-up says "Wi-Fi set up again as it was. Restarting CarPlay to use the Wi-Fi link." for a moment, and the connecting screen shows the reset's steps. Chosen with no session up, during a call or while not parked, the session that takes it stays on USB, and the line says "Wi-Fi set up again as it was. This session stays on USB; Reset connection switches to Wi-Fi."

Carlink sends a kept set-up only to the adapter it took it off, and never changes another adapter's link. If that adapter refuses it or no longer has the Wi-Fi link, or this head unit can't read it any more, Carlink forgets it, and Settings asks for the set-up again.

### Removing the Wi-Fi link

**Remove the Wi-Fi link** › **Remove** asks first, then takes the link off the adapter and forgets all of it on this head unit, a set-up kept for USB included. With Wi-Fi chosen, **Adapter connection** goes back to **USB bridge**, and the Remove row reads "Removed. Carlink uses USB." Without the bridge that USB is USB direct, and **Remove** says so before you tap it: "This head unit has no USB bridge, so Carlink opens the adapter itself: allow USB access if Android asks." With no connection to the adapter, the link is forgotten here only, and the adapter keeps its own until it is removed while connected; the row says so. After removing the adapter's Wi-Fi, you can also forget its network in the car's Wi-Fi settings.

### Hotspot and channels

With **Wi-Fi** chosen under **Settings › Adapter Config › Adapter connection** and **Wi-Fi link** set to **Hotspot**, the adapter and the head unit both join a hotspot: a phone's, the vehicle's own, or another device's. Its band is set on the device that serves it (on an iPhone, **Settings › Personal Hotspot › Maximize Compatibility** on is 2.4 GHz, off is 5 GHz). The adapter has one radio, so it starts CarPlay's Wi-Fi on the hotspot's channel whenever it can hear the hotspot.

If the hotspot shows up on another channel while CarPlay is already running, the adapter doesn't cut CarPlay to move. For example, the hotspot was off when CarPlay started, so CarPlay came up on the adapter's own 5 GHz channel, and then the hotspot appears on 2.4 GHz; or the hotspot's band is switched mid-drive. Then:

- The Wi-Fi link stays off for that drive, and Carlink uses USB through the bridge. With no bridge, Carlink waits for Wi-Fi instead, and since nothing is on the screen to cut, the adapter moves by itself.
- At the next start of CarPlay or of the adapter, the adapter follows the hotspot and the Wi-Fi link works again.
- Before any iPhone has connected for wireless CarPlay, the adapter moves by itself once it has heard the hotspot twice, a minute apart.

**What to do:** nothing; it comes back at the next start. To avoid it, turn the hotspot on before you start the vehicle. **Settings › About** and **Adapter connection** say how Carlink is connected: "Connected over Wi-Fi (hotspot)" or "Connected over USB (bridge)". A link set up while CarPlay is running takes effect from the adapter's next start.

**If the iPhone won't join after switching to Hotspot:** on the iPhone, open **Settings › Wi-Fi**, tap **Edit**, and remove the adapter's network (its name starts with `CarLink-`) from the known networks. Leave Bluetooth and the vehicle's entry in **Settings › General › CarPlay** as they are. The iPhone keeps a saved record of the adapter's network from when it ran on 5 GHz and can keep looking for it there; with that record gone, the phone takes the channel the adapter tells it.

### Updating the adapter

When Carlink has a newer OCBM for the adapter, **Settings › Adapter Config** shows "OCBM x.y.z available" with **Update**, which works while parked and not during a call. Update asks once more: CarPlay goes away for a few minutes while the adapter installs the update and restarts, and if the new version doesn't pass the adapter's start-up self-test or doesn't connect to Carlink, the adapter puts back the version it had. The update goes to the adapter over whatever connection Carlink has, the Wi-Fi link included. The Wi-Fi link itself needs OCBM 3.0.0, so an adapter on an older version takes that update over USB, or from a USB stick as OCBM's own documentation describes.

OCBM 3.0.0 updates OCBM 2.7.1 or newer. An adapter on 2.7.0 or older takes it in two steps, each an update of its own, with its own question and its own trial:

1. "Step 1 of 2" installs OCBM 2.7.1. It needs about 3.3 MB free on the adapter.
2. Once the adapter runs 2.7.1, "Step 2 of 2" installs OCBM 3.0.0. It needs about 2 MB free.

Step 2 never starts unasked. Carlink checks the room before each step: an adapter short of it is told how much it needs, and one still in its install trial (stock CarPlay kept) is asked to finish its install first, which makes the room.

### Known limits

- **One radio.** In Hotspot mode the adapter's CarPlay Wi-Fi shares the hotspot's channel. When the two end up on different channels, Settings says so: "One radio serves both, so CarPlay may slow down." The next start brings them together again.
- **A hotspot that appears on another channel mid-drive** doesn't interrupt CarPlay. The Wi-Fi link waits for the next start, and Carlink uses USB through the bridge meanwhile, or, with no bridge, waits for Wi-Fi ([Hotspot and channels](#hotspot-and-channels)).
- **Listing networks** takes the adapter's one radio off CarPlay's channel: Refresh may pause CarPlay for a few seconds.
- **No internet over the adapter's Wi-Fi** for the head unit.
- **A session on USB stays on USB** until Reset connection, the next start, or a Wi-Fi set-up of yours, after which Carlink restarts CarPlay on the link by itself (only while parked, and not during a call).
- **No turn icons** on the cluster and HUD without the USB bridge ([What the USB bridge adds](#what-the-usb-bridge-adds)).
- **The first set-up needs USB:** USB direct, which Android asks you to allow, or the bridge. A head unit that never shows Android's prompt, or doesn't let Carlink open the adapter, needs the bridge for it ([The first set-up needs USB](#the-first-set-up-needs-usb)).
- **Without the bridge, Android can ask again** each time Carlink goes back to USB: before the set-up, after Remove, with a key this head unit can't read, or with Wi-Fi chosen again while no session was up ([When Android asks again](#when-android-asks-again)). On the owner's truck (3 Dec 2026) Android asked once and its OK held through the set-up; that is one vehicle.
- **Without the bridge, no USB to fall back to.** With the Wi-Fi link set up, Carlink waits for Wi-Fi ([Wi-Fi first, then USB](#wi-fi-first-then-usb)). If the adapter refuses this head unit's Wi-Fi key, there is then no connection to send the set-up again over: choose **USB direct** under **Adapter connection**, allow USB access, then choose **Wi-Fi** again (and set it up again if Settings asks).
- **A wrong hotspot name or password, without the bridge.** The adapter takes a set-up before it tries the hotspot, so Carlink then waits on Wi-Fi for an adapter that can't join, and choosing **USB direct** and then **Wi-Fi** again sends the same set-up back. **Remove** the Wi-Fi link (the row shows with USB chosen too), then set it up again.

## Under the hood

**Version 4.00**, out through Google Play internal testing and tested in the truck with every release. `:app`, `:bridge` and `:bridge-api` build; ktlint, detekt, Android lint and **1710 unit tests** pass.

### Adapter

This app requires a Carlinkit CPC200-CCPA. The app will flash it with a custom firmware. You may find the adapter here: 
https://a.co/d/08Xugr5Z

The adapter runs lvalen91's OCBM userspace, installed and recovered per his documentation (`ocbm/docs/ops/`). Add phone and the phone order appear only when the adapter reports that it supports them. Lane guidance from the iPhone needs an adapter built with the lane guidance change.

### Modules

| Module | Role |
| --- | --- |
| `:app` | Display app (`com.enigy.carlink3`). Decodes HEVC CarPlay over OCBM, renders, handles touch/audio/mic, drives the AAOS media card and the cluster/HUD turn-by-turn via the Templates Host. Play-shippable. |
| `:bridge` | Optional sideloaded USB bridge, package `android.car.usb.handler`. Holds the adapter's USB permission silently on every attach, relays the raw OCBM bulk stream to the app over a socket, and hosts the cluster icon `ContentProvider`. From 1.0.9 it updates itself when you tap Update in Settings › Adapter Config, parked: the one thing it reaches the internet for is fetching the bridge APK Carlink pins from Carlink's GitHub release, which it checks against the pinned size and SHA-256 before installing. Carlink itself never downloads or installs an APK. |
| `:bridge-api` | AIDL contract between the two. |

Removed from OCBM: `:projection` (Raspberry Pi target), `:car-system-stubs` (system APIs a third-party app cannot hold) and `:usbhandler` (OCBM's untested proof of the permission grant, superseded by `:bridge`).

### Engineering notes

- **Transport:** three implementations of OCBM's `RawBulkTransport`, under an unchanged `OcbmClient`. `BridgeBulkTransport`: the bridge relays the adapter's bulk stream raw (API 3); it gets USB permission silently on every attach and shows a one-tap prompt for an adapter that attached during boot. `UsbDirectTransport`: Carlink opens the adapter itself after Android's own permission prompt, which the GM head unit shows too (the owner's truck, 3 Dec 2026); Android keeps the OK until the adapter is replugged or restarts. `WifiBulkTransport`: OCBM over TCP inside OCBW v1 (a link key set once, HMAC-SHA256 proofs, ChaCha20-Poly1305 records), with no bridge needed: on a hotspot both join, where the adapter is found by its mDNS advert, or on the adapter's own Wi-Fi, where it is the network's DHCP server and Carlink asks Android for that network with no internet required; either way on a socket bound to the Wi-Fi network. The link key, the hotspot's WPA key and the adapter's Wi-Fi password are kept sealed by an Android Keystore key.
- **Cluster/HUD navigation:** Carlink-legacy's Templates Host pipeline (`cluster/`, `navigation/`, the compose icon store) is the base. `navigation/OcbmNavigationFeed` turns the box's `routeGuidance` / `maneuver` JSON (`CH_METADATA`) into the `NavigationState` it renders, including the exit label ("Exit 123 · John Smith Rd") and the lanes. Junction spoke angles (`junctionAngles` / `junctionExitAngle`) are consumed when the box emits them, which OCBM does since it took the ExitInfo selector; against an older box, roundabout icons fall back to the static glyph per maneuver type.
- **CI and protocol drift:** `.github/workflows/gate.yml` runs the same gate as local on every push and PR. It first runs `tools/proto_check.py`, which compares the Kotlin `OcbmProto.kt` against the reference copy of OCBM's canonical table in `proto/` (OCBM's own checker only sees clients inside its repo). Refresh `proto/ocbm-proto.lib.rs` whenever the box is rebuilt from a newer OCBM.
- **AAOS integration:** [docs/ANDROID_AND_AAOS.md](docs/ANDROID_AND_AAOS.md) — why the app stays third-party, the USB permission route through `android.car.usb.handler`, what Android's own prompt does on the GM head unit (with the vehicle test of 3 Dec 2026), and the head unit's limits. It moved here from OCBM with OCBM 1.0.5.
- **Style gates:** files ported byte-identical from Carlink-legacy are excluded from ktlint in `.editorconfig` (`ktlint = disabled` per file), and their detekt findings are baselined. Carlink-legacy ran ktlint with `ignoreFailures=true`, so it never shaped them. Everything written for Carlink is gated.

See `NOTICE.md` for provenance.

## Releasing

`.github/workflows/release.yml` is Carlink-legacy's release pipeline with the names changed. It signs the `sideloadRelease` AAB and the bridge APK with the upload key from the `CARLINK_*` secrets, uploads the AAB to Google Play (`com.enigy.carlink3`) and attaches both to a GitHub Release.

- **Version:** `appVersionCode` in `app/build.gradle.kts` is the only number to bump. `versionName` derives from it (100 is 1.00, 101 is 1.01), and the release tag must be `v<appVersionCode>`.
- **Tag push `vNNN`:** build, upload to Internal testing, GitHub Release. **Manual run** from main: pick the track; untick *Upload* to build only. Runs from other branches never upload.
- **Naming a release:** the bump commit carries the summary (`[7] Connecting screen, call-audio choices`, not `Bump appVersionCode`), since it is the workflow run's title. The annotated tag's message becomes the GitHub Release title and intro (`git tag -a v7 -m "Carlink v7: …"`).
- **Play Console, once:** create the app (`com.enigy.carlink3`), grant the existing service account release rights to it, and upload the first AAB from the workflow artifact by hand. The API only accepts drafts until an app has been rolled out once (the step then fails with `status=completed`; rerun after the first manual rollout). The bridge's caller pins are committed in `bridge/build.gradle.kts`; a `CARLINK3_CALLER_CERTS` repository variable replaces the release list.
- **Local release builds** need a `keystore.properties` next to `settings.gradle.kts` (gitignored, same keys the workflow writes). Without it, release variants build unsigned and debug is unaffected.

## Privacy

Carlink collects no data: no analytics, telemetry, crash reporting, ads or accounts. What little it sends, and what it keeps on the head unit, is in [PRIVACY.md](PRIVACY.md). The Wi-Fi link's key and set-up stay on the head unit, sealed, and go only to your adapter, never online: [SECURITY.md](SECURITY.md#the-wi-fi-link) says what is kept and sent, and what the link's encryption covers. Security problems: [SECURITY.md](SECURITY.md).

## License

Public domain (Unlicense), like both parents.
