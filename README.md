# قارئ PDF

PWA: open a PDF, rename it, download it. Appears in Android's Share menu once installed from Chrome.

No build step. Host the folder as it is over HTTPS (GitHub Pages: Settings > Pages > Deploy from a branch > main / root).
After any change, raise `VERSION` in `sw.js`.

PDF files stay on the device. Rendering: [PDF.js](https://github.com/mozilla/pdf.js) 4.10.38 (Apache 2.0).
