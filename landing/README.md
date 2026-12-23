# Void IDE: landing

The app's own site, for the subdomain void.xalilov.uz: what Void IDE is, and its privacy policy
(Google Play needs a public URL for it: https://void.xalilov.uz/privacy).

Plain HTML and CSS, nothing to build: deploy this folder as the site's root. `vercel.json` gives
clean URLs (`/privacy` serves `privacy.html`); on another static host, `/privacy.html` works too.

- `index.html`: the landing page
- `privacy.html`: the privacy policy. Keep it true to what the app does: change it, and its date,
  when the app starts to use a new permission or to send anything anywhere.
- `style.css`, `icon.svg`
- `img/`: four of the store screenshots, made smaller
