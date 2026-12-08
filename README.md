# PlantLens

An Android app that identifies plants and trees through the camera, with a live overlay. Identification runs entirely on the phone. The internet is used only when you tap **Check for updates**.

## Install

**[Download PlantLens.apk](https://github.com/tonyispht/PlantLens/releases/latest/download/PlantLens.apk)** (about 350 MB, Android 10 or newer, 64-bit ARM)

Open the file and allow your browser to install apps when Android asks.

## What it does

- Live identification of about 15,000 plant species, saying genus or family when it is not sure of the species
- Uses your location (optional) to favour plants that grow near you, and shows native, introduced or invasive
- Combines several views of one plant: leaf, bark, fruit
- Warns about a list of dangerous plants. **The list is not complete. No warning does not mean safe.**
- Identifies photos from your gallery
- Keeps a journal of finds with a map
- Warns about plants that harm cats and dogs, from a list checked against the ASPCA and Pet Poison Helpline. **This list is not complete either.**
- **Explore:** plants commonly recorded around you this season, three daily missions drawn from them, and badges for your collection
- Shares a find as a picture card (no location on it)
- Counts down while you hold on a new plant, then names it
- Updates itself from this repository when you ask it to (settings, the ⚙ at the top)

**Never eat or touch a plant because an app named it.**

## Support

[Buy me a coffee](https://buymeacoffee.com/Tonyispht)

## Build from source

You need JDK 17+, the Android SDK (platform 35) and Gradle 8.14.

The model is too large for git. It is inside the APK, so download `PlantLens.apk` from the link above and copy it out, then build:

```
unzip -j PlantLens.apk assets/model.onnx -d app/src/main/assets/
echo "sdk.dir=/path/to/Android/sdk" > local.properties
gradle assembleRelease
```

The release build is signed with your own debug key.

## Credits

- [BioCLIP 2](https://huggingface.co/imageomics/bioclip-2) by the Imageomics Institute (MIT), converted to an 8-bit ONNX image encoder
- Species names and regional observation counts from [iNaturalist](https://www.inaturalist.org)
- Map outlines from Natural Earth (public domain) and us-atlas (ISC)
- ONNX Runtime (MIT) and CameraX (Apache 2.0)

Licence texts are in [NOTICE.txt](app/src/main/assets/NOTICE.txt).
