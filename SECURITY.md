# Security policy

Please report security problems in Carlink privately through GitHub, never in a public issue. You will hear back within 7 days.

For the privacy policy, please see: [PRIVACY.md](https://github.com/enigy/carlink/blob/main/PRIVACY.md)

## Supported versions

Only the newest release gets security fixes. Update to it before reporting, if you can.

| Component | Supported | Where it comes from |
| --- | --- | --- |
| Carlink app (`com.enigy.carlink3`) | The newest release (3.36 today) | Google Play, or the APK on the GitHub release |
| Carlink USB Bridge | The version the newest release ships (1.0.9 today) | `app/carlink_bridge.apk` in this repo, and the GitHub release |
| OCBM adapter software | Reported to its own repo, [enigy/ocbm](https://github.com/enigy/ocbm) | The adapter's one-file install |
| Older app and bridge versions | No |  |

## Reporting a vulnerability

Use GitHub's private reporting: open this repo's **Security** tab and choose **Report a vulnerability**. Only the maintainer sees the report. Please don't open a public issue, pull request or discussion about it.

Include what you can of:

- The Carlink version (Settings › About › App version) and the USB Bridge version (Settings › Adapter Config › USB bridge).
- The head unit, and the adapter's firmware (OCBM version or Carlinkit stock).
- What an attacker can do, and what they need first: physical access, a paired phone, being on the adapter's Wi-Fi or the hotspot it shares with the head unit, or nothing.
- Steps to reproduce, or a proof of concept.
- Whether you plan to publish, and when.

Not sure whether something is a security problem? Report it privately anyway.

## What happens next

Carlink has one maintainer, so these are targets, not guarantees. You will hear back within **7 days**, with a first assessment within **14 days**. Fixes ship as a normal Carlink release on Google Play and GitHub.

| Severity | Example in Carlink | Fix target |
| --- | --- | --- |
| Critical | Code runs in Carlink or the USB Bridge without physical access; driver-safety limits switched off without the driver | 14 days |
| High | Another app on the head unit uses the USB Bridge without the owner approving it, or reaches the bridge's access calls (only Carlink may); someone without the Wi-Fi link's key reads or changes what the link carries; the adapter's Wi-Fi password, the Wi-Fi link's key, a hotspot's WPA key, Bluetooth keys, contacts or location leak | 30 days |
| Medium | Needs a paired phone, a place on the adapter's Wi-Fi or the hotspot, or a modified adapter; a crash an attacker can trigger at will | 90 days |
| Low | Hardening, or needs an unlocked or rooted head unit | A later release |

Please keep the report private until a fix is released, or for 90 days, whichever comes first. If you need longer or shorter, say so and we'll agree to a date.

## Scope

In scope:

- **The Carlink app**: how it handles what the adapter and the iPhone send it, its settings and saved data, what it sends over the network (lyrics lookups to LRCLIB, release downloads from GitHub), and its Wi-Fi link to the adapter ([below](#the-wi-fi-link)).
- **The Carlink USB Bridge**: it should answer only Carlink builds signed with the pinned keys, and its icon provider only the car's system apps. From 1.0.8 the owner may approve other apps, by package and signing key, and hand them the adapter. An app the owner didn't approve reaching the adapter, an approved app reaching it without a handover, or any app but Carlink reaching an access call (approve, hand over and the rest) is High. What an approved app does with the adapter while the owner has handed it over is the owner's choice, not a vulnerability. From 1.0.9 the bridge reaches the internet for one thing only: fetching its own update from the GitHub release Carlink pins, when the owner taps Update in Settings, parked. The bridge checks the file's size, SHA-256, package name and version code before it installs it, and only Carlink may ask; an update from anywhere else, or one installed without the owner's tap, is Critical.
- **Cluster and HUD**: the cluster service should bind only to the car's own templates host.
- **Logs**: Save Logs should hide phone names, Bluetooth addresses, callers and places. A personal detail that gets through is a bug to report here.
- **This repo's build and release pipeline**: the GitHub Actions workflows, signing, and the Google Play upload.
- **Adapter conversion and updates in the app**: checking an installer or update package before anything reaches the adapter.

Out of scope here (please report to the owner):

- **OCBM, the adapter's own software**, to [enigy/ocbm](https://github.com/enigy/ocbm). If you can't tell which side a problem is on, report it here and we'll route it.
- **Apple** (iOS, CarPlay), **GM** (the head unit, Android Automotive), **Carlinkit** (the adapter's stock firmware), **LRCLIB** and **Google Play**.
- Problems that need someone to already control the head unit (root, adb, a debug build installed by hand), or that only affect debug builds.
- Missing hardening with no attack behind it, such as a dependency's CVE that Carlink's code never reaches.

## The Wi-Fi link

From Carlink 4.00 the app can reach its adapter over Wi-Fi as well as USB ([README](README.md#the-wi-fi-link)). This is what the link keeps and sends, and what protects it.

**Kept on the head unit**, in Carlink's private storage:

- **The link key:** 32 random bytes Carlink makes at the first set-up and shares with the adapter. A set-up again keeps it; Remove forgets it, and the next set-up makes a new one.
- **For a hotspot:** its name, and the WPA key the set-up sent: a hash of the hotspot's password, made on the head unit the way WPA2 makes it (PBKDF2 over the password and the name). The password itself is never sent or kept. Carlink keeps the hash so it can send the set-up to the adapter again after a switch to USB and back. The hash can't be turned back into the password except by guessing, but it is all a device needs to join that hotspot: treat it like the password for that network.
- **For the adapter's Wi-Fi:** that network's name and password, as the adapter gives them, so Settings can show them (the password only while parked) for you to join it.
- **Which adapter it was set up on:** the adapter's serial number and its Wi-Fi and Bluetooth addresses, each kept only as a short hash (16 hex digits of SHA-256), to tell that adapter from another; never the identifiers themselves. The hashes aren't salted, so they keep the identifiers out of sight rather than secret: a guessed address can be checked against them.
- **The adapter's last address** on the link's network, to try first.

The link key, the hotspot's WPA key and the adapter's Wi-Fi password are sealed: encrypted with an AES-256-GCM key that the head unit's Android Keystore holds and doesn't hand out, so Carlink's files alone can't open them, on that head unit or any other. If that Keystore key is ever lost, Carlink says it can no longer read its Wi-Fi key and asks for the set-up again. Carlink writes none of these secrets to its logs. **Remove the Wi-Fi link** (Settings › Adapter Config) deletes all of the above, and takes the link off the adapter too while Carlink is connected to it. Uninstalling Carlink deletes it from the head unit.

**Sent only to the adapter Carlink is connected to**, never to the internet or the developer: at a set-up, the link key and, for a hotspot, its name and WPA key, or, for the adapter's Wi-Fi, the band; the adapter answers that one with its network's name and password. A set-up goes over the connection Carlink has: USB, or the Wi-Fi link itself (a change of mode). After a switch to USB and back, Carlink sends the kept set-up only to the adapter it took it off, matched by the hashes above, never to another. The adapter keeps the key and the hotspot's name and WPA key on its own flash until the link is removed; that side is OCBM's.

**What the link protects.** The Wi-Fi link runs OCBW v1 (`app/src/main/kotlin/com/carlink/ocbm/OcbwLink.kt`; OCBM's `docs/carplay/01_OCBM_PROTOCOL.md`):

- Both ends prove they hold the link key before anything else, with HMAC-SHA256 over fresh random values from each side. Carlink proves first, so someone who connects without the key learns nothing but the adapter's random value, and an impostor adapter can't give the proof Carlink checks. The handshake never sends the key itself.
- Every record after that is encrypted and authenticated with ChaCha20-Poly1305, under keys made for that connection from the link key and both random values (HKDF-SHA256), one for each direction. A record that is changed, replayed, reordered or dropped fails its check and ends the link.

So someone on the hotspot or the adapter's Wi-Fi without the key can't read the session (CarPlay's picture and sound, touch, the microphone, the adapter's root console and updates) or slip anything into it.

**What it doesn't protect:**

- **That the adapter is there.** Its address, its port, and how much is sent and when are visible to anyone on the same network. The adapter also advertises itself there with an id made from the link key, which reveals nothing of the key but stays the same for as long as the key does.
- **The link staying up.** Anyone who can disturb the Wi-Fi can cut it. Carlink then falls back to USB through the bridge, or waits for Wi-Fi.
- **Past sessions, once the key is out.** Each connection's keys come from the link key and values sent in the open, so someone who recorded a session and later gets the key, from the head unit or the adapter, can read it. There is no forward secrecy.
- **The first set-up over the adapter's set-up Wi-Fi.** Its exchange is encrypted, but nothing proves to either side who the other is: the network's password is public, trust is first-come within the window, and the 4-digit code is a check against mistakes, not against an attacker in radio range. Carlink doesn't offer it: on an adapter with the NXP IW416 radio, the one OCBM ships on, the set-up Wi-Fi isn't heard at all today, and the first set-up needs USB ([README](README.md#the-first-set-up-needs-usb)).
- **USB.** Nothing on the cable is encrypted, as before the Wi-Fi link: a set-up over USB carries the link key and a hotspot's WPA key in the clear. The adapter's answer to a set-up of its own Wi-Fi over USB also carries that network's name and password in the clear. The cable's protection is that it is in your vehicle.
- **The Wi-Fi networks themselves**, which are as safe as their own passwords, and your iPhone's CarPlay session with the adapter, which is Apple's protocol. The link adds nothing to either.
- **In Hotspot mode, other devices on the hotspot can reach the adapter.** The adapter joins the hotspot as one more device, and its CarPlay receiver answers on that network too, not only on the adapter's own Wi-Fi. Another device on the same hotspot could keep CarPlay from starting, or pair itself with the adapter. Share the hotspot's password only with people you trust. A later version limits the receiver to the adapter's own Wi-Fi.

Whoever has the link key and a place on that network can control the adapter as Carlink does. If you think the key is out, remove the Wi-Fi link while Carlink is connected, then set it up again for a new key.

**Adapter updates aren't signed, by design.** The owner may put any update on their own adapter, as on a factory Carlinkit adapter, from Carlink or a USB stick. Carlink checks the size and SHA-256 of the package it pins before it sends a byte of it; the adapter checks that a package arrived whole, not who built it. Over the Wi-Fi link an update needs the link key, like any other command. OCBM's disclaimer stands: no update is guaranteed to succeed, least of all one the OCBM project did not build. An update the owner chose to install is not a vulnerability.

## Driver safety

Carlink runs on a car's screen while it is driven, so anything that could distract the driver is treated as a security problem too. It is the user's responsibility and acceptance of installing Carlink that they use its features and capabilities in a safe and legal manner. However, if a bug is found that the user believes to cause unnecessary distraction, then we strongly encourage the user to report it here.

## Keep secrets out of reports

Some files hold keys that would let someone into your car's adapter. Never attach these, privately or publicly:

- The adapter's flash backup and anything else on the conversion stick: `OCBM_BACKUP`, `identity.tgz`, `mtd*.bin`. They hold its Wi-Fi password and Bluetooth keys.
- Anything copied off an adapter that has a Wi-Fi link, such as `/etc/ocbm/wifi_link`: it holds the link key and a hotspot's name and WPA key.
- Signing keys or keystores, other than the public `keystores/debug.p12`.

Saved logs are redacted, but read them before attaching one, and cut anything personal that got through.

## Good-faith research and credit

Test only on a head unit, adapter, phone and accounts that are yours. Never test while driving, and never on someone else's car. Research done that way and reported here privately is welcome; it won't lead to complaints from this project.

Each fix's release notes credit the reporter, by the name you choose, unless you ask to stay anonymous. Carlink is a free, unpaid project and offers no bounty.
