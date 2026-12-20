# libbox.aar

Nova uses the prebuilt **libbox.aar** from [sing-box](https://github.com/SagerNet/sing-box) / sing-box-for-android as its VPN core.

The full AAR is ~114 MB and includes ABIs Nova does not need, so it is **not committed to this repository**. Download the Nova-trimmed `libbox.aar` (~55 MB, keeps `arm64-v8a` + `x86_64`) from the repository's **Releases** page and place it at:

```
app/libs/libbox.aar
```

Then build normally with the Gradle wrapper. See the root README for details and licensing notes.
