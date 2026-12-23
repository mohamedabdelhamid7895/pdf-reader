# قارئ PDF

A PWA and Android app: open a PDF, rename it, download it. Appears in Android's Share menu once installed from Chrome.

No build step. Host the folder as it is over HTTPS (GitHub Pages: Settings > Pages > Deploy from a branch > main / root).
After any change, raise `VERSION` in `sw.js`.

PDF files stay on the device. Rendering: [PDF.js](https://github.com/mozilla/pdf.js) 4.10.38 (Apache 2.0).

## Android app

`android/` is a small app around the site. It adds "Open with" and "Share" for PDFs and saves to Downloads.
GitHub Actions builds it on every change in `android/` and puts `pdf-reader.apk` under Releases.
The app shows the live site, so a new design needs no new APK. To update the APK over an installed one, set the
signing secrets described in `android/build.sh`.
