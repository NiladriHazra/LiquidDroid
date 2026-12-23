# LiquidDroid playground

The [live site](https://liquiddroid.pages.dev/) pairs interactive browser examples with separate videos of the Android controls. Visitors can change the device frame, move between examples, copy Kotlin or an integration prompt and watch the matching phone capture. The browser has its own local state. There is no connection to a handset.

## Local preview

Run from the repository root with Node.js 22 or later and Python 3.

```sh
out="$(node site/build.mjs)"
python3 -m http.server 4397 --bind 127.0.0.1 --directory "$out"
```

Open [the local playground](http://127.0.0.1:4397/). The build stages a fresh, allowlisted folder under `build/website/`. For local development only, serving `site/` directly picks up edits on reload.

## Add a component

1. Add its ID, display name, example, API symbols, parameter notes and links to [catalog.mjs](catalog.mjs). Use the actual public Kotlin API. Update the import list in [explorer.mjs](explorer.mjs) when needed.
2. Implement its preview in the owning controls, pickers, layers or scenes module. Keep state when the device changes. Release listeners and timers when an example is replaced.
3. Record a reviewed clip under `clips/<id>.mp4`. Only attach media after a visitor requests playback.
4. Follow the [test guide](tests/README.md) to verify the catalog, Kotlin compilation, device frames, keyboard navigation and recordings.

## Publish

The site uses static Cloudflare Pages Direct Upload. Confirm the account and project before an authorized production update. Publish the staged directory only. Keep source checkouts, recordings before review, credentials and Android packages out of the deployment.

```sh
wrangler whoami
out="$(node site/build.mjs)"
wrangler pages deploy "$out" --project-name liquiddroid --branch main
cmp "$out/build.txt" <(curl -fsS https://liquiddroid.pages.dev/build.txt)
python3 -B site/tests/browser.py --base https://liquiddroid.pages.dev/
```

Camera, microphone and geolocation are disabled by the response headers. The app has no analytics or third-party scripts. Videos are loaded on demand. GitHub controls access to the source, installation bundle and APK.
