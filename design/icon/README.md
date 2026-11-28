# App icon

`c-v-cursor.svg` is the source drawing ("V_": a V monogram and a cursor). `make_icon.py`
renders everything from the same geometry and the brand colours:

```sh
pip install pillow
python make_icon.py out/
```

- `out/res/mipmap-*`: Android legacy bitmaps. The adaptive icon itself is XML in
  `android/app/src/main/res` and is kept by hand.
- `out/play/icon-512.png`: the Play Store icon (copied here as `play-icon-512.png`).
- `out/ios/`: copied here as `ios/`.

## iOS

`ios/AppIcon.appiconset` has a 1024 px icon for each appearance: light, dark and tinted.
Drop the folder into the app's `Assets.xcassets`; Xcode rounds the corners.

For the iOS 26 Liquid Glass look, build an `.icon` in Icon Composer instead: add
`ios/layers/1-v.svg` and `2-cursor.svg` as two layers and set the background to `#FAFAFA`
(dark: `#181A1F`, with the V in `#F5F5F4`). Then use that `.icon` in place of the asset set.
