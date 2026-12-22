ANDROID - Busbar Search (.apk)
Built by the workflow "Build Android" (GitHub > Actions). Result: app-debug.apk
Copy the .apk to the phone and open it. Allow "Install unknown apps" for the app you use to open it.
If Play Protect asks to scan: Install anyway. Works offline.

NOTE (build 49): the folder "native" holds a small Android plugin (PdfPrintPlugin.java + MainActivity.java).
The workflow copies it into the generated project automatically, so keep the folder when you upload.
It gives the real Android print dialog. Upload the whole Android folder again and run "Build Android".
Build 50: Android sharing and "Save to Downloads" also use this native plugin (needs the "native" folder, including file_paths.xml).
Build 51: print uses the native WebView print adapter (printHtml) + Save as (file picker). Keep the whole native folder.
