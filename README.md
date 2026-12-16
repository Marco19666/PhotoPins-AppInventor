# PhotoPins (Image Interactive) for MIT App Inventor

**PhotoPins** turns a standard MIT App Inventor **WebViewer** into an interactive image canvas. Add touch-positioned pins to a photograph, move and style them, and attach rich content to each pin. The extension generates the HTML, CSS, and JavaScript internally, so you do not need to write web code or load temporary HTML files.

## What it can do
- Display images from HTTP/HTTPS URLs, Android content URIs, file URLs, local paths, and app assets.
- Add pins by tapping the image, select them, drag them to new positions, and change their color and size.
- Attach text, speech bubbles, images, links, YouTube and Spotify content, maps, PDFs, 360° panoramas, 3D models, photo galleries, audio and direct video files, Excel files, and Google Sheets.
- Save a project as JSON and restore it later.
- Export the interactive image as a standalone HTML file, or copy its HTML source to the Android clipboard.

## Quick start
1. Add a standard WebViewer component to your screen.
2. Add the PhotoPins extension and connect the WebViewer once, for example from Screen.Initialize.
3. Set the image URL or local path.
4. Enable pin insertion, tap the image to create pins, then disable insertion when finished.
5. Select a pin and use the action editor to attach content.

Example block sequence:

    call PhotoPins1.SetWebViewer(WebViewer1)
    call PhotoPins1.SetImage("https://example.com/photo.jpg")
    call PhotoPins1.SetPinInsertionMode(true)

The image coordinates reported by events are percentages from 0 to 100, measured against the displayed image area.

## Documentation
See [Block reference and usage guide](docs/BLOCKS.md) for the main blocks, events, supported content types, and examples.

## Notes
- Pin insertion is disabled by default to prevent accidental pin creation.
- Image and linked content must be reachable by the device. Some embedded services may also require Internet access and may enforce their own sharing or embedding permissions.
- PDF display uses PDF.js. Exported HTML may use an external proxy for cross-origin PDF access; the remote PDF must be publicly reachable and within the proxy service's limits.
- GLB and GLTF models are supported by the 3D viewer. 3MF files are not displayed directly in the current implementation; convert them to GLB/GLTF first.
- This extension uses a standard App Inventor WebViewer and is a non-visible component.

## Build
The GitHub Actions workflow builds the Image-Interactive-AIX extension artifact from the repository source.
