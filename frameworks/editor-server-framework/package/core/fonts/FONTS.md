# Bundled fonts

The Designer editors (Designer: Grid, Designer: Shell) use Outfit for their own UI: menus, panes, the Inspector. The preview keeps Bitwig's look and doesn't use it. Outfit is under the SIL Open Font License 1.1, which allows bundling it with software as long as its licence goes with it. It is a third-party file, so git ignores it: copy these three files from the loader's `loader/src/loader/app/resources/patchbay/loader/fonts/` (the same files Patchbay's window bundles; source and SHA-256 in its `FONTS.md`) before building. Without them the editors fall back to the platform's fonts.

| File | SHA-256 |
|---|---|
| Outfit-Regular.ttf | 3b64ac4f6ab6a8eebddd4b0bc03c811c43602e11e176382ab0ee6be615ab861b |
| Outfit-SemiBold.ttf | bf2e1d2a6ec2a67952e8b36edd2b2bb9f340c0cdd10b0ad5145b4dbbc1339608 |
| OFL-Outfit.txt | c676351bf8576b9aba743cd5eaa8c0e7ee0d51f805d720447b4df4ddb6a2e416 |
