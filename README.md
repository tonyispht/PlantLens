# PlantLens

An Android app that identifies plants and trees through the camera, with a live overlay. Identification runs entirely on the phone, and nothing about your pictures or location is sent anywhere. The internet is used for two things: checking for a new version (automatic, can be turned off in settings), and fetching extra photos when you ask for them.

## Install

**[Download PlantLens.apk](https://github.com/tonyispht/PlantLens/releases/latest/download/PlantLens.apk)** (about 420 MB, Android 10 or newer, 64-bit ARM)

Open the file and allow your browser to install apps when Android asks.

## What it does

- Live identification of about 15,000 plant species, saying genus or family when it is not sure of the species
- Uses your location (optional) to favour plants that grow near you, and shows native, introduced or invasive
- Combines several views of one plant: leaf, bark, fruit
- **Compare:** the top three guesses with their confidence, reference photos and look-alikes
- **Look-alike warnings:** when the best guess has a dangerous twin (wild carrot and water hemlock, Virginia creeper and poison ivy), it says so even if the twin is not among the guesses
- Asks you to retake a picture that is too dark, blurry or too far away
- **Plant pages:** description, habitat, bloom season, edible and medicinal notes (with a caution), toxicity, cultural uses and history, and reference photos, all offline for thousands of species
- Warns about a list of dangerous plants. **The list is not complete. No warning does not mean safe.**
- Identifies photos from your gallery
- Keeps a journal of finds with a map
- Warns about plants that harm cats and dogs, from a list checked against the ASPCA and Pet Poison Helpline. **This list is not complete either.**
- **Near me:** plants commonly recorded around you this month, with filters for what is in bloom, trees and plants to be careful of, plus three daily missions and badges
- Shares a find as a picture card (no location on it)
- Counts down while you hold on a new plant, then names it
- Updates itself from this repository: it tells you when a new version is out, shows what changed, and installs it over the old one with your journal kept

**Never eat or touch a plant because an app named it.**

## Support

[Buy me a coffee](https://buymeacoffee.com/Tonyispht)

## Build from source

You need JDK 17+, the Android SDK (platform 35) and Gradle 8.14.

The model, plant pages and reference photos are too large for git. They are inside the APK, so download `PlantLens.apk` from the link above and copy them out, then build:

```
unzip -j PlantLens.apk assets/model.onnx assets/pages.pak assets/photos.pak -d app/src/main/assets/
echo "sdk.dir=/path/to/Android/sdk" > local.properties
gradle assembleRelease
```

The release build is signed with your own debug key.

## Credits

- [BioCLIP 2](https://huggingface.co/imageomics/bioclip-2) by the Imageomics Institute (MIT), converted to an 8-bit ONNX image encoder
- Species names, regional observation counts and flowering months from [iNaturalist](https://www.inaturalist.org)
- Plant page text from [English Wikipedia](https://en.wikipedia.org), shortened, under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)
- Reference photos by iNaturalist observers under CC0, CC BY or CC BY-SA; each is credited where it is shown, cropped and resized
- Map outlines from Natural Earth (public domain) and us-atlas (ISC)
- ONNX Runtime (MIT) and CameraX (Apache 2.0)

Licence texts are in [NOTICE.txt](app/src/main/assets/NOTICE.txt).
