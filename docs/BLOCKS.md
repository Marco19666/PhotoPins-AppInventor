# PhotoPins block reference

This guide covers the main blocks needed to create, edit, save, and publish an interactive image. The extension also includes content-list helper blocks for preparing the choices shown in the pin action editor.

## 1. Connect the viewer and load an image

| Block | Purpose |
|---|---|
| SetWebViewer(WebViewer) | Connects the standard WebViewer already placed on the screen. Call it once, normally from Screen.Initialize. |
| SetImage(source) | Displays an image. Accepts HTTP/HTTPS URLs, content:// URIs, file:// URLs, absolute file paths, and paths relative to the app's assets. |
| ClearImage() | Clears the image and all pins from the display. |
| SetImageFit(mode) | Selects the image fitting mode: contain, cover, or fill. |

**Fit modes**
- contain: shows the entire image; empty space may remain around it.
- cover: fills the available area; some image edges may be cropped.
- fill: stretches the image to fill the area and may change its proportions.

## 2. Create and edit pins

| Block | Purpose |
|---|---|
| SetPinInsertionMode(enabled) | Enables or disables pin creation when the user taps an empty area of the image. It is off by default. |
| UpdateSelectedPinStyle(color, size) | Changes the selected pin's color and size. Use a hexadecimal color such as #FF8800; size is in dp and must be from 6 to 100. |
| DeleteSelectedPin() | Deletes the currently selected pin. |
| ClearAllPins() | Deletes every pin from the current image. |
| PinCount | Read-only property that returns the current number of pins. |

When insertion mode is enabled, tapping the image creates a pin and selects it. Tap a pin to select it; drag it to move it. The extension assigns each pin an ID automatically.

## 3. Attach content to a pin

Select a pin first, then call one of these blocks:
- AddActionToSelectedPin(): opens the action editor to assign the pin's first action.
- EditSelectedPinAction(): opens the editor with the current action so it can be changed.
- RemovePinAction(id): removes the action from the pin with the specified ID. The ID is supplied by the WhenPinSelected event.

The action editor supports these content types:

| Content type | What it displays |
|---|---|
| Text | A text panel, optionally with a title. |
| Speech bubble | Text in a callout-style bubble. |
| Image | A single image. |
| Captioned image | An image with a caption. |
| Photo gallery | A gallery containing multiple images, with previous/next navigation. |
| Link | A web page or URL. |
| YouTube | An embedded YouTube video. |
| Spotify | An embedded Spotify item. |
| Map | A location or Google Maps embed. |
| PDF | A PDF document rendered with PDF.js. |
| 360° panorama | An equirectangular panorama or an HTML virtual-tour URL. |
| 3D model | A GLB/GLTF model or an embedded Sketchfab model. |
| Audio | An MP3, M4A, OGG, or WAV file. |
| Excel | An XLS/XLSX file displayed through Office online viewer. |
| Google Sheets | A shared or published Google Sheet. |

### Prepare content lists

The following blocks add entries to the lists used by the action editor. Call a block once for each item; previous entries are retained.
- AddImage(url)
- AddLink(url)
- AddYouTube(url)
- AddSpotify(url)
- AddGalleryPhoto(url)
- AddCaptionedImage(url, caption)
- AddAudio(url)
- AddExcelFile(url)
- AddGoogleSheet(url)
- AddMap(url)
- AddPDF(url)
- AddPanorama(url)
- Add3DModel(url)

Most list entries require an HTTP/HTTPS URL. Map entries can be a location name or a map URL. The action editor lets you choose from the items prepared for the selected content type. Text and speech-bubble actions can be entered directly in the editor.

**Service requirements:** embedded pages and media must permit access from the device and, where applicable, embedding in a WebView. A PDF URL must be publicly reachable by the PDF rendering service. 360° panorama images work best in 2:1 equirectangular format. 3MF is not directly supported; convert it to GLB/GLTF. External services can change their policies or availability.

## 4. Save, export, and restore

| Block | Purpose |
|---|---|
| ExportProject() | Returns a JSON string containing the image source, fit mode, pins, and their actions. Store this string to preserve an editable project. |
| ImportProject(json) | Restores a project previously returned by ExportProject(). |
| ExportHTML() | Returns the complete HTML source for the interactive image. Save the returned text as an .html file with App Inventor's File component. |
| SaveHTMLFile() | Opens Android's document picker and saves the generated HTML file. |
| CopyHTMLToClipboard() | Copies the generated HTML source to the Android clipboard. |

The exported HTML is intended to run independently of the App Inventor screen, but external images, embedded media, libraries, and PDF proxy access still depend on the network and the services hosting them.

## 5. Events and property

| Event / property | Parameters / result | When it occurs |
|---|---|---|
| WhenImageTapped(x, y) | X and Y percentages | The user taps an empty area of the image. |
| WhenPinSelected(id, x, y) | Pin ID and X/Y percentages | A pin is selected. Use the ID with RemovePinAction. |
| WhenPinMoved(id, x, y) | Pin ID and final X/Y percentages | The user finishes dragging a pin. |
| WhenImageLoaded() | — | The image has loaded in the WebViewer. |
| WhenProjectLoaded() | — | A JSON project has been imported successfully. |
| WhenHTMLCopied() | — | HTML source has been copied to the clipboard. |
| WhenHTMLSaved(uri) | Saved document URI | The HTML file has been saved. |
| WhenError(errorCode, errorMessage) | Error code and readable message | An operation fails. |
| PinCount | Integer | Read-only number of pins currently stored. |

**Coordinates:** X and Y are percentages from 0 to 100 relative to the actual displayed image area, not the full screen.

## 6. Minimal example

1. In Screen.Initialize, call SetWebViewer(WebViewer1).
2. Call SetImage("https://example.com/photo.jpg").
3. Call SetPinInsertionMode(true).
4. Let the user tap the image to create pins.
5. Call SetPinInsertionMode(false) when pin placement is complete.
6. In WhenPinSelected, call AddActionToSelectedPin() to add an action, or EditSelectedPinAction() to change an existing action.
7. Use ExportProject() to store an editable project, or SaveHTMLFile() to create an HTML version.
