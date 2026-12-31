# Test fixture: a custom view

Test-only, never released. `fixture.TestView` is a custom view, offered through Framework: Nitro Devices' `custom_views` as **Test: levels and roles**. It draws the plug-in's input and output levels as two bars, and two roles, **Amount** (continuous) and **Switch** (toggle), with their parameter's name and text. An unassigned role shows "none".

`fixture.py` builds it and runs `FixtureViewCheck` offline, with no Bitwig launch. The check covers:

- the declaration in `panel-items.json`, read as Nitro Devices reads an enabled mod's, and bad declarations refused;
- roles and levels, through a `ViewSource` as Framework: Shell supplies one;
- the missing-view path: the registry gives no widget for a view no enabled mod offers, so Framework: Shell shows its "missing" box;
- teardown: the view's listeners are released and its source closed.

```
python fixture.py --registrar <Nitro Devices helper.jar> --registrar-src <custom-device-registrar folder>
                  --bitwig <bitwig.jar> --bitwig <libs.jar> --api <bml-api.jar> --out <folder>
```

It prints `FIXTURE_VIEW_OK`. The builder's own tests (`builder/test/custom_view.html`, `custom_view_fit.html`) use the same view's declaration.

To try the view in Bitwig, wrap `fixture.jar` and `panel-items.json` as a mod in a test install only: a `mod.json` that requires Nitro Devices 1.9.0 and registers `panel-items.json` with the `custom-device-registrar` consumer.
