# Install Carlink and upgrade a CPC200-CCPA to OCBM 3.0.0

For Carlink 4.18 on a GM Android Automotive radio and the **Carlinkit CPC200-CCPA (A15W)** in the US. OCBM changes the adapter firmware. Carlink and USB Bridge are Android apps on the radio. Your iPhone only needs pairing.

**Stop if the adapter is a CP2A, reports a different model, or cannot be identified.** Flashing the wrong image or interrupting power can leave it unusable. Park, end calls and allow time for several restarts with stable power. Never unplug during a write, install or self-test. The [OCBM release notes](https://github.com/enigy/ocbm/releases/tag/installer-3.0.0) explain compatibility and regional limits.

## Pick your starting point

| What the adapter runs | Where to start |
|---|---|
| Unknown or factory Carlinkit firmware | Step 1, then check the exact version in Step 2 |
| Factory 2025.10.15.1127 | Set up Carlink in Step 1, then go to Step 3 |
| Still stock after **REFUSED — Not enough flash** for 3.0.0 | Step 4 for the smaller **2.7.1 installer image** |
| Standard OCBM one-file install, 1.0.1 through 2.7.0 | Steps 5–7. Update to 2.7.1, then separately to 3.0.0 |
| OCBM 2.7.1 | Steps 5–7. Update directly to 3.0.0 |
| OCBM 3.0.0 | Step 8. Keep the stock fallback if you want it |
| Hand-built installation, unknown OCBM version or unsupported update | Stop and check the [migration guide](https://github.com/enigy/ocbm/blob/v3.0.0/MIGRATING.md) before writing anything |

**Three USB connections serve different purposes.** Put the bridge drive directly in the radio. Put the firmware drive in the adapter. For the OCBM install and updates, connect the adapter itself to the truck's **USB data port** with Carlink open. A charger is only used for the separate factory firmware procedure in Step 2.

## 1. Prepare the radio and USB drive

1. Install Carlink from [Google Play](https://play.google.com/store/apps/details?id=com.enigy.carlink3) on the radio. Give the radio internet access for app downloads. Leave the adapter disconnected for now.
2. Back up a USB drive before formatting it. Formatting erases the drive. For guided conversion, use **FAT32, 16 GB or smaller**, with at least **64 MB free**. A simple USB 2.0 drive with one FAT32 partition and an MBR partition table is a good first choice. On a Mac choose MS-DOS (FAT) and Master Boot Record, then verify FAT32. On Windows select FAT32 and enable file name extensions.
3. For guided stock conversion, download **carlink_bridge-1.0.9.apk** from [Carlink 4.18 assets](https://github.com/enigy/carlink/releases/tag/v418). Copy the APK to the drive. The AAB is for Play distribution. If you already run OCBM, USB direct can handle updates without the bridge. You can skip the bridge installation and continue at Step 5.
4. Plug the drive directly into the truck. In Carlink, tap **USB bridge not installed → Open Files**, select the drive, tap the APK and follow Android's install prompts. If the USB permission question hides the panel, disconnect the adapter and reopen Carlink. Verify **Settings → Adapter Config → USB bridge** shows 1.0.9 or later. Eject the drive.
5. If the radio blocks APK installation, skip the guided conversion and use the manual 3.0.0 installer in Step 3 after checking Step 2. Use **USB direct** for the first OCBM connection and approve the USB prompt.

## 2. Check the factory firmware

Plug the adapter into the truck **with no drive in the adapter**. Open Carlink and allow Carlink USB Bridge to access **Auto Box**. Read the model and firmware on the detection screen. If necessary, while still on stock, check **Box Info** at `192.168.43.1` on a phone connected to the adapter's Wi-Fi.

**Already on 2025.10.15.1127?** Skip to Step 3. The installer requires that exact build. A newer number such as 2026.07.31.1733 still fails the check.

If the build differs, confirm compatibility for your exact A15W with the supplier before changing it. A downgrade may be necessary. The following is the [community stock-image procedure](https://github.com/lvalen91/CPC200-CCPA_resources/tree/main/carlinkit/firmware_stock), outside Carlink. Stop if compatibility is uncertain.

1. Download the raw **A15W_Update_2025.10.15.1127.img** from that archive. Check the file using the verification section below. Rename it exactly **A15W_Update.img**. Put it at the top level of a clean FAT32 drive. Eject the drive.
2. With the adapter unpowered, insert the drive into it. Connect the adapter to a stable single-port USB charger. Avoid multiport chargers that can momentarily interrupt power.
3. Look for the adapter LEDs to flash red and blue, usually within 30 seconds. When flashing ends and red stays on, wait **one more minute** before removing power and the drive. A drive activity light alone does not prove success.
4. Reconnect the adapter without the drive. Verify **2025.10.15.1127**. If the version did not change, check the exact file name, FAT32 layout and another drive. Stop if still unsuccessful.
5. Move the factory image off the drive. **The factory image and both OCBM installers all use the same filename.** Keep them in separate, clearly named folders on the computer.

## 3. Convert stock directly to OCBM 3.0.0

**Guided route with USB Bridge**

1. Start with the adapter connected to the truck's data port, Carlink open and the stick out. Select **Convert to OCBM → Convert**. The radio downloads and checks the image.
2. Only when prompted, put the prepared stick into the **adapter** without disconnecting it. Allow bridge access to the stick if asked. Writing can begin automatically. If asked to replace an image, confirm only after checking what is on the stick.
3. Wait for Carlink to finish writing and verifying. **Only when Carlink asks**, unplug and reconnect the adapter to the truck with the stick still inside. Keep Carlink open.
4. Allow a few minutes for the restart and self-test. Wait for the result. If Carlink specifically asks you to reconnect with the stick still in to read the report, follow that prompt.

**Manual route without the guided writer**

Download **A15W_Update.img** from the [3.0.0 installer release](https://github.com/enigy/ocbm/releases/tag/installer-3.0.0) and verify it. Use the manual image procedure in Step 4 with this **3.0.0** file. If guided conversion already refused for internal flash, repeating the same image by hand will not save space.

**Check the result.** Once complete, read the latest `OCBM_RESULT.txt` on the stick or the report in Carlink. **INSTALLED** and version **3.0.0** lead to Steps 5 and 8. **REFUSED** specifically for insufficient adapter flash while still stock leads to Step 4. For other messages, see Troubleshooting.

## 4. When 3.0.0 will not fit

**Guided fallback in Carlink 4.18**

1. Stay in the same conversion session. Leave the same stick in the adapter. Carlink checks the latest refusal, the stick and the rejected 3.0.0 image. A larger stick cannot increase the adapter’s internal flash.
2. At **Use the smaller OCBM installer?**, tap **Install 2.7.1**. Carlink gets the smaller image, verifies it, writes it to the stick and reads it back. No computer is needed for this step. If the download fails, check internet access and retry from that screen.
3. Wait for the replug prompt. Leave the stick in and reconnect the adapter to the truck’s USB data port. Wait for installation and the startup test. If it fails again, stop and save the latest report.
4. Once Carlink confirms 2.7.1, follow Steps 5–7. Removing stock and updating to 3.0.0 each require a separate decision.

**Manual route if the guided option is unavailable**

If the app restarted, the stick changed or the latest report cannot be verified, Carlink may not offer the smaller image. Confirm the latest result before proceeding. Never treat a timeout, rollback or full USB drive as an internal flash refusal.


Use this route only on the verified stock base. For a flash-space refusal, get **A15W_Update.img** and its matching **A15W_Update.img.sha256** from the [2.7.1 installer release](https://github.com/enigy/ocbm/releases/tag/installer-2.7.1). The **v2.7.1 update archive cannot convert stock**.

1. Verify the selected image. Keep any existing backup intact. Move old images, update archives and retry or restore markers off the drive. Copy just the selected `A15W_Update.img` to the top level. Eject safely.
2. Put the stick in the **unpowered adapter**. With Carlink open, plug the adapter into the **truck's USB data port**. Approve access if asked. Leave power connected through the restart and self-test, typically about two minutes.
3. Wait for completion. Check `OCBM_RESULT.txt` for **INSTALLED** and confirm the installed version in Carlink. If the smaller image also fails, stop and preserve the report. Never delete adapter system files by hand.
4. For **2.7.1**, continue through Steps 5–7. For a successful manual **3.0.0** install, do Steps 5 and 8.

## 5. Protect the backup and prove CarPlay works

1. Once installation has completed, remove the drive. Keep the first installation stick and copy its entire **OCBM_BACKUP** folder to a private computer. It contains this adapter's factory flash, Wi-Fi password and Bluetooth keys. A later backup may reflect a modified adapter. Never post the folder or use another adapter's backup.
2. Turn on Bluetooth and Wi-Fi on the iPhone. If an old pairing exists for this adapter, forget it under **Settings → Bluetooth** and remove its matching entry under **Settings → General → CarPlay**.
3. Tap **Pair iPhone** in Carlink, or **Settings → Phones → Add phone**. Choose the displayed adapter name on the iPhone, confirm pairing and tap **Use CarPlay** if asked.
4. Verify the picture, sound and a normal reconnect. Check the adapter version under **Settings → Adapter Config → Adapter firmware**. If already on 3.0.0, go to Step 8. If CarPlay does not work, keep the fallback.

## 6. Make room only if needed

Open **Settings → Adapter Config → Stock CarPlay** and read the status before proceeding.

| Status | What to do |
|---|---|
| **Kept as a fallback** | The adapter is in its install trial. Try **Update**. If asked to make room, read the warning below. |
| **Removed when this drive ends** | Confirmation is recorded. End the session normally, then reconnect at the next start and allow the self-test to finish. |
| **Removed** | The install is final. Proceed to Step 7. If space still looks low, leave it connected for up to three minutes for a recheck. |

**Removing stock CarPlay gives up automatic factory fallback.** You will need the private backup to restore stock. Only proceed after saving it, checking the [recovery instructions](https://github.com/enigy/ocbm/blob/v3.0.0/docs/ops/01_RECOVERY.md), passing the startup self-test and successfully using CarPlay. Otherwise cancel.

If you accept that tradeoff, tap **Finish the install** when asked to make room, or **Remove stock CarPlay** in Adapter Config and confirm. Do this once. Let the session end normally and check for **Removed** at the next start. Do not cut power to force cleanup. Return to **Update** after the space is available.

## 7. Update an adapter already running OCBM

1. Stay on USB, keep the radio online and open Carlink. While parked and off calls, choose **Settings → Adapter Config → Update** beside the offered OCBM version.
2. For supported **1.0.1–2.7.0** installations, confirm **2.7.1** first. Wait for the restart, self-test and reconnect. Verify the version. If already on **2.7.1**, skip this update.
3. Return to **Adapter Config**, select **Update** for **3.0.0** and confirm separately. The second update never starts automatically. Keep Carlink open until the adapter reconnects and the update is confirmed.
4. If the app times out, let the restart finish and check the actual version and update status before retrying. If it already shows 3.0.0 and works after reconnecting, stop. If still installing or testing, wait.

**Manual USB update if the app cannot deliver the package**

After confirming the adapter is idle and has room, use the release for the **next** version only.

| Starting OCBM | Copy these two assets to the root of the FAT32 drive |
|---|---|
| 1.0.1–2.7.0 | [v2.7.1](https://github.com/enigy/ocbm/releases/tag/v2.7.1) — `ocbm-update-2.7.1.tgz` and `ocbm-update-2.7.1.tgz.sha256` |
| 2.7.1 | [v3.0.0](https://github.com/enigy/ocbm/releases/tag/v3.0.0) — `ocbm-update-3.0.0.tgz` and `ocbm-update-3.0.0.tgz.sha256` |

Keep the archive compressed. Leave only one update pair, no active installer image or retry/restore markers. Preserve the backup. Eject the drive, insert it into the unpowered adapter and connect to the truck with Carlink open. Keep power on through the restart and reconnect. Check for **UPDATED** in the latest `OCBM_RESULT.txt` and verify the version in Carlink before the next step. A USB update still needs internal flash.

## 8. Verify completion

Confirm **OCBM 3.0.0** under **Settings → Adapter Config → Adapter firmware**, then test CarPlay audio, navigation and the next normal reconnect. USB is a complete setup. Wi-Fi between the adapter and radio is optional and is configured over USB first under **Adapter Config → Adapter connection → Wi-Fi**. Check the actual connection status below the selector. Use only a trusted hotspot. See the [Wi-Fi setup guide](https://github.com/enigy/carlink/tree/v417#install-for-wi-fi).

## Troubleshooting

| What you see | Next step |
|---|---|
| Carlink sees only a drive | For guided detection, start with no stick in the adapter. For manual image installation, the stick goes in before power. |
| USB drive not recognized or short of space | Check FAT32, available space and the first partition. Try a different small USB 2.0 stick. Protect existing backups before reformatting. |
| **REFUSED** with “Not enough flash” | This is internal adapter space. On stock use Step 4. On OCBM check Step 6. A larger stick cannot increase adapter flash. |
| **STOPPED** | Changes may already have been made. Save the stick, report and backup. Check the recovery instructions before another attempt. |
| **BACK TO STOCK** or “ocbmd is not running” | The trial failed. Verify the current version, cable, truck data port and Carlink access. If the report specifically asks for **OCBM_RETRY**, correct the failure first. Use **Try again** for the same guided image or place an empty file named `OCBM_RETRY` without an extension beside the matching manual image for one retry. This does not override space checks. |
| **ROLLED BACK** after an update | Check which OCBM version was restored. Keep the report and resolve the cause before trying the same update again. |
| Repeated failure, missing backup or no update offer | Stop. Record model, stock or OCBM version, bridge version, Stock CarPlay status and the exact error with free and required KB. Share only a redacted report, never the backup. |

## Verify a download

Download from the named release's **Assets**. Skip GitHub source-code archives. On a Mac run `shasum -a 256 A15W_Update.img` in the download folder. On Windows PowerShell run `Get-FileHash .\A15W_Update.img -Algorithm SHA256`. Substitute the actual filename as needed. Compare all 64 characters with the matching release checksum. Stop on any mismatch.

| Image | SHA-256 |
|---|---|
| [Factory archive 2025.10.15.1127](https://github.com/lvalen91/CPC200-CCPA_resources/tree/main/carlinkit/firmware_stock), checked against the community copy | `24589f1b71b95d87379ee2a10e130e939cd45c28bcd3ec328499f5bbd2bc477e` |
| OCBM installer 2.7.1 | `1a785314935505ae3d19f0b5eb565196d0384418214a3602f194250442c89d52` |
| OCBM installer 3.0.0 | `8560ddbe62751b45f78833394a042d080c1e06eb477a82fcb2a18683ea26a8fa` |

The stock checksum identifies the archived file. It cannot establish compatibility with a particular adapter.
