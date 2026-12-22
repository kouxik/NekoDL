# NekoDL phone acceptance checklist

Use a 32-bit or 64-bit ARM phone with Android 10 or newer. Install the preview Actions artifact as described in the README. Use test media you are allowed to save. This list describes checks to perform, not results from a physical device.

## Theme, vibration and public posts

- Set Android to dark, select Light in NekoDL and close it from Recents. Cold launch twice. Check the background behind the logo and name. Repeat with Android set to light and NekoDL set to Dark, AMOLED and System. Check the very first frame as well as the animated logo. On Android 10 and 11 expect the previous screen to remain visible until NekoDL can draw. Return to System and change the phone theme to check that the previous override is gone.
- With Android touch vibration enabled, turn on **Settings → Interaction → Haptic feedback**. Feel for one short pulse, try **Test vibration**, change tabs and pause a download. Disable the setting and check that these actions stay silent.
- Paste a public Instagram photo post. Check the preview, then save and view it through the Photos filter. Try a carousel containing a photo and a video. Check the count, filenames, saved file types and independent retry of a slide. For a four-photo post tap **Deselect all**. Confirm download is disabled. Select photos 2 and 4 while thumbnails load. Switch tabs and come back. Confirm **Download 2 items**, then verify only those two images appear in Pictures and history. Repeat with `?img_index=3` and verify only slide 3 starts checked. An unpreviewed offline album should explain that all slides will be queued.
- Repeat five Home → Downloads → Settings → Home cycles, then scroll up and down through the album. Compare the first and second pass, both idle and with two transfers active. On phones with **Profile HWUI rendering** in Developer options, the on-screen bars can help spot long frames. Turn the overlay off afterward. Record the phone model, refresh rate, build and action if a stall repeats.
- Share a public TikTok video. Test the full link and a short link to the same video. Confirm preview, saved playback with sound and the TikTok filter. A login requirement or an unavailable post should show an error without saving a file.

## 1 · Preview, formats and names

- Share a public Instagram Reel to NekoDL, then paste a YouTube video and a Short separately. Check the title, creator, thumbnail and duration where supplied. A preview makes network requests. Saving still requires a tap.
- Cold launch from the home screen. Check the logo and name animation. Tap during the animation to skip it.
- Tap Home → Settings → Downloads before each transition finishes. Repeat in reverse and try Back mid-transition. Verify the last selected screen, label and floating highlight agree. Look for a hard vertical cut through a card or a glimpse of Downloads during a direct Home → Settings jump.
- Check that the floating bar shows one name beside the selected icon. Tap both edges of the selected item and the two smaller targets. Try jumping from Home to Settings and tapping Downloads while the pill is still moving. Check the transfer count during an active download. With TalkBack, check all three names and the selected state. Repeat in a right-to-left locale and with enlarged text.
- Swipe left and right, then try a short slow drag. It should settle back on the same screen. Scroll vertically and move the horizontal filter row. Confirm neither unexpectedly switches tabs. Scroll Settings to the bottom and check that the last item clears the floating bar. Switch away and return to check the scroll position.
- Repeat during a transfer, with large text and with system animations disabled. Check that progress continues and the bar stays responsive. Try sharing a public link into NekoDL while a transition is running. Home should show the link.
- Share a known 4K video you can save. Compare Source max with the selected quality. Open the quality sheet and compare codecs and sizes. Check HDR and all listed frame rates. If both 30 and 60 are listed, check the actual selected rate at each tier. Repeat with portrait 1440p, a lower-resolution clip and a direct file. Check the final resolution and sound using file information on your phone. Allow extra space for two tracks and the combined output.
- Paste a previously affected public YouTube link and verify that the video thumbnail replaces the cat placeholder. Open another link and check that the image changes.
- Save a high-quality thumbnail and check the dimensions in Gallery. Ensure the file reflects the source artwork or opening video frame. Check that Wi-Fi only defers transfer on cellular data.
- Compare Best with the available 1080p, 720p and 480p choices. The number is an upper bound on the shorter dimension, including portrait video. Check that the displayed resolution and transfer size reflect the selected stream. Direct links preserve their source resolution.
- If audio continues over a black picture in Gallery, repeat with Compatible · H.264 and compare beginning, middle and end. Note the selected codec and dimensions in both cases.
- Try a clip with sound. Save it once as MP3 and once as M4A. Check for audio in Music, then listen to the beginning and end. Try a silent clip and verify that audio export fails cleanly. Save a thumbnail and check Pictures.
- Choose a filename style in Settings and use a title containing slashes, emoji and punctuation. Check that files stay in the selected subfolder. Repeat a download and verify the first file remains.

## 2 · Queue and recovery

- On Wi-Fi, save a video with separate tracks. Pause and resume mid-transfer. Check the combined size and playback with sound. Repeat on mobile data with Wi-Fi only disabled if your plan allows.
- Paste three distinct HTTPS links, one per line. With the default concurrency of two, check that at most two run at a time. Confirm tapping Retry restarts a failed entry independently.
- Allow notifications on Android 13 or newer, switch to another app and lock the screen during a large transfer. Check the progress notification and tap it to return. Repeat with permission denied. Progress should still be available in Downloads.
- Pause, resume and cancel different items. Confirm cancelled entries disappear without a visible incomplete file. A resume only appends if the source confirms a matching strong ETag and byte range. Otherwise a fresh download may be needed.
- Enable Wi-Fi only and disconnect Wi-Fi. Check that the queue waits. Restore Wi-Fi. Force-stop once during a download, reopen NekoDL and resume the interrupted item. Android may stop long data-sync services, particularly on Android 15 and newer.
- Test an offline device, an unsupported webpage, a private post and low storage. Record only the visible error message. Do not share signed media URLs or private links.

## 3 · Library and preferences

- Check that tabs, download actions and a long press on a saved entry are silent by default. Enable Settings → Interaction → Haptic feedback. Reopen NekoDL and check that the preference persists. Disable it and repeat. System touch feedback settings can also affect the result.

- Check the saved count and size after a completed transfer. Open the actions sheet with the three dots, dismiss it by swiping down, then reopen it and cancel a delete. The file should still play. Verify the selected theme preview and open the default format sheet. Edit a subfolder containing a slash and confirm the cleaned folder name appears before saving.
- Tap a saved video or track to play it. Try orientation changes, seek and pause. Long-press an item to copy the original URL, share the file or open its folder. Some file managers cannot open a folder URI.
- Search for a title or creator and filter by type and source. Delete one expendable file and verify it leaves storage. Clear history and verify other files remain in Gallery or Music.
- Try light, dark, AMOLED and system appearance. Check dynamic color on Android 12+. Test large text and TalkBack. Turn on clipboard detection, copy a supported HTTPS link and return to Home. Check the shortcut is offered. Turn detection off and verify it disappears.
- Restart and confirm preferences persist. Previously saved files from older versions are not indexed automatically.

## 4 · Support, project details and updates

- Check Home in light, dark and AMOLED. The yellow cup opens the developer’s Buy Me a Coffee profile. Verify the destination without making a payment. Repeat during a transfer and with large text. Check that TalkBack describes the action.
- Go to Settings. Check that the last section lists kouxik and kouxik/NekoDL. Open both links in your browser.
- Tap **Check for updates**. Check the installed version, the no-release message and the link to any available stable release. Disconnect and repeat. Enable Wi-Fi only on mobile data and check that no network lookup starts.
- For two permanently signed builds, follow the [upgrade test](signing.md). Keep existing user data safe during the test.
