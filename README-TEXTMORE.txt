TEXTMORE  -  our own SMS app (like TextBee). Sends texts from THIS phone's SIM. TextMore has no limit and no account.

BUILD THE APK (no computer tools needed, GitHub builds it for you, ~5 minutes)
 1) On github.com make a NEW repository (private is fine), e.g. "textmore".
 2) Upload ALL files and folders from this zip. Important: the hidden folder  .github  must go too
    (drag the whole contents of the unzipped folder into the GitHub upload page).
 3) Open the repo > Actions tab > "Build TextMore APK" (it also starts by itself after the upload).
    Wait for the green check mark.
 4) Click the finished run > Artifacts > TextMore-APK. Unzip it: TextMore.apk is your app.
 5) Upload TextMore.apk to MediaFire and share the link. Install: tap the file, allow "install unknown apps".

FIRST USE ON THE PHONE
 - Open TextMore. Tap ALLOW for SMS (and notifications).
 - Tap "Keep running in background (battery)" and allow it.
 - Website address: https://attendance-ngmnhs.site.je/     API key: the SMS_API_KEY from config.php
 - Tap "Save and START". It checks the website every few seconds and sends the texts the school system queues
   (arrival / late / out texts for SMS-only parents, and bulk messages made in the admin TextMore page).
 - Send ONE test text first (section 3 in the app).

SEND TO A NUMBERS FILE (section 2)
 - Choose numbers file: .txt or .csv, one number per line, optional name after a comma:  09171234567,Maria
 - Type the message ( {name} becomes the name ), tap SEND TO ALL NOW. It sends from the phone, with a pause
   between texts (default 1 second), keeps going with the screen off, and you can pause and continue.

THE API (our own, on the website:  https://attendance-ngmnhs.site.je/textmore-api.php )
 POST + JSON + header  X-API-Key: <SMS_API_KEY>
   {"action":"send","phone":"09171234567","message":"Hello"}                       queue one text
   {"action":"bulk","message":"Hi {parent}!","numbers":["0917...","0918..."]}     queue many (or all parents if no numbers)
   {"action":"status"}   counts       {"action":"devices"}   which phones are online      {"action":"retry_failed"}
 Any program (Python, PHP, Excel macro, another website) can call it; the TextMore phone sends the texts.

HONEST LIMITS
 - Android itself asks "Allow / Deny" when an app sends more than about 30 texts in 30 minutes. Tap "Always allow".
   If you do not, the rest wait. This is Android, not TextMore. Your SIM load and your carrier still apply.
 - Keep the phone on, with signal and internet. Keep the API key private.
