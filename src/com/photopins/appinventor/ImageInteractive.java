package com.photopins.appinventor;

import android.app.Activity;
import android.content.Intent;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.net.Uri;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.view.View;
import com.google.appinventor.components.annotations.DesignerComponent;
import com.google.appinventor.components.annotations.SimpleEvent;
import com.google.appinventor.components.annotations.SimpleFunction;
import com.google.appinventor.components.annotations.SimpleObject;
import com.google.appinventor.components.annotations.SimpleProperty;
import com.google.appinventor.components.common.ComponentCategory;
import com.google.appinventor.components.runtime.ActivityResultListener;
import com.google.appinventor.components.runtime.AndroidNonvisibleComponent;
import com.google.appinventor.components.runtime.ComponentContainer;
import com.google.appinventor.components.runtime.EventDispatcher;
import com.google.appinventor.components.runtime.WebViewer;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.BufferedWriter;
import java.nio.charset.Charset;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

@DesignerComponent(
  version = 37,
  description = "Create interactive, pin-enabled images using a standard MIT App Inventor WebViewer.",
  category = ComponentCategory.EXTENSION,
  nonVisible = true,
  iconName = "aiwebres/photopins.png"
)
@SimpleObject(external = true)
public class ImageInteractive extends AndroidNonvisibleComponent implements ActivityResultListener {
  private int saveHtmlRequestCode = 0;
  private String pendingHtml = "";
  private WebView webView;
  private String imageSource = "";
  private String fitMode = "contain";
  private String defaultPinColor = "#ADD8E6";
  private int defaultPinSize = 18;
  private long nextPinSequence = 1;
  private String selectedPinId = "";
  private boolean insertionMode = false;
  private final LinkedHashMap<String, PinData> pins = new LinkedHashMap<String, PinData>();
  private final LinkedHashMap<String, LinkedHashMap<String,String>> actionLists = new LinkedHashMap<String, LinkedHashMap<String,String>>();

  private static class PinData {
    String id;
    double x;
    double y;
    String color;
    int size;
    boolean visible;
    String actionType = "";
    String actionTitle = "";
    String actionContent = "";
    PinData(String id, double x, double y, String color, int size, boolean visible) {
      this.id=id; this.x=x; this.y=y; this.color=color; this.size=size; this.visible=visible;
    }
  }

  public ImageInteractive(ComponentContainer container) { super(container.$form()); }

  @SimpleFunction(description="Connect the standard WebViewer component on the current screen. Call once, for example from Screen.Initialize.")
  public void SetWebViewer(WebViewer viewer) {
    if (viewer == null || !(viewer.getView() instanceof WebView)) {
      webView = null;
      WhenError("WEBVIEWER_NON_VALIDO", "Connect a standard MIT App Inventor WebViewer component.");
      return;
    }
    webView = (WebView) viewer.getView();
    WebSettings settings = webView.getSettings();
    settings.setJavaScriptEnabled(true);
    settings.setDomStorageEnabled(true);
    settings.setAllowFileAccess(true);
    settings.setAllowContentAccess(true);
    webView.addJavascriptInterface(new PinBridge(), "ImageInteractiveBridge");
    render();
  }

  @SimpleFunction(description="Set the image to display. Accepts an HTTP/HTTPS URL, content:// URI, file path, or app asset.")
  public void SetImage(String source) {
    if (source == null || source.trim().length() == 0) {
      WhenError("IMMAGINE_NON_VALIDA", "The image path or URL is empty.");
      return;
    }
    imageSource = normalizeSource(source.trim());
    render();
  }

  @SimpleFunction(description="Clears the displayed image and all its pins.")
  public void ClearImage() {
    imageSource = "";
    render();
  }

  @SimpleFunction(description="Set how the image fits the available area: Contain, Cover, or Fill.")
  public void SetImageFit(String mode) {
    if (mode == null) return;
    String m = mode.trim().toLowerCase(Locale.US);
    if (m.equals("contieni") || m.equals("contain")) fitMode = "contain";
    else if (m.equals("riempi") || m.equals("cover")) fitMode = "cover";
    else if (m.equals("allunga") || m.equals("fill")) fitMode = "fill";
    else {
      WhenError("MODALITA_NON_VALIDA", "Usa Contain, Cover oppure Fill.");
      return;
    }
    render();
  }



  @SimpleFunction(description="Enable or disable pin insertion mode. It is disabled by default.")
  public void SetPinInsertionMode(boolean enabled) { insertionMode = enabled; }

  @SimpleFunction(description="Change the color and size of the selected pin.")
  public void UpdateSelectedPinStyle(String color, int size) {
    PinData p = pins.get(selectedPinId);
    if (p == null) { WhenError("NESSUN_PIN_SELEZIONATO", "Select a pin before editing it."); return; }
    if (!isColor(color) || size < 6 || size > 100) {
      WhenError("STILE_NON_VALIDO", "Invalid hexadecimal color or size outside the 6-100 dp range."); return;
    }
    p.color=color; p.size=size; render();
  }

  // Registra una voce alla volta usando nome e URL separati.
  private void addActionItem(String category, String name, String url) {
    String n = name == null ? "" : name.trim();
    String u = url == null ? "" : url.trim();
    if (n.length() == 0 || u.length() == 0) {
      WhenError("CONTENUTO_NON_VALIDO", "Nome e URL non possono essere vuoti.");
      return;
    }
    if (!(u.startsWith("http://") || u.startsWith("https://"))) {
      WhenError("URL_NON_VALIDO", "Sono accettati URL http:// e https://.");
      return;
    }
    LinkedHashMap<String,String> items = actionLists.get(category);
    if (items == null) {
      items = new LinkedHashMap<String,String>();
      actionLists.put(category, items);
    }
    items.put(n, u);
    render();
  }

  @SimpleFunction(description="Add an image URL to the Images list. Each call adds one item.")
  public void AddImage(String url) { addActionItem("image", url, url); }
  @SimpleFunction(description="Add a URL to the Links list. Each call adds one item.")
  public void AddLink(String url) { addActionItem("link", url, url); }
  @SimpleFunction(description="Add a YouTube URL to the YouTube list. Each call adds one item.")
  public void AddYouTube(String url) { addActionItem("youtube", url, url); }
  @SimpleFunction(description="Add a Spotify URL to the Spotify list. Each call adds one item.")
  public void AddSpotify(String url) { addActionItem("spotify", url, url); }
  @SimpleFunction(description="Add a photo to the pin gallery. Call once for each photo.")
  public void AddGalleryPhoto(String url) { addActionItem("gallery", url, url); }
  @SimpleFunction(description="Add an image with a caption. Parameters: image URL and caption text.")
  public void AddCaptionedImage(String url, String caption) {
    String u=url==null?"":url.trim(), t=caption==null?"":caption.trim();
    if(u.length()==0||t.length()==0){WhenError("CONTENUTO_NON_VALIDO","Enter an image URL and a caption.");return;}
    if(!(u.startsWith("http://")||u.startsWith("https://"))){WhenError("URL_NON_VALIDO","L'immagine deve avere un URL http:// o https://.");return;}
    LinkedHashMap<String,String> items=actionLists.get("imageText");
    if(items==null){items=new LinkedHashMap<String,String>();actionLists.put("imageText",items);}
    items.put(t,u);render();
  }
  @SimpleFunction(description="Add a direct MP4, WebM, or OGG video file URL.")
  public void AddVideo(String url) { addActionItem("video", url, url); }
  @SimpleFunction(description="Add an MP3, M4A, OGG, or WAV audio file using its URL.")
  public void AddAudio(String url) { addActionItem("audio", url, url); }
  @SimpleFunction(description="Add a publicly accessible XLS or XLSX Excel file using its URL.")
  public void AddExcelFile(String url) { addActionItem("excel", url, url); }
  @SimpleFunction(description="Add a Google Sheet using its sharing or published URL.")
  public void AddGoogleSheet(String url) { addActionItem("sheet", url, url); }
  @SimpleFunction(description="Add a Google Maps Embed URL. Each call adds one item.")
  public void AddMap(String url) {
    String value = url == null ? "" : url.trim();
    if (value.length() == 0) { WhenError("CONTENUTO_NON_VALIDO", "The map address or URL is empty."); return; }
    LinkedHashMap<String,String> items = actionLists.get("map");
    if (items == null) { items = new LinkedHashMap<String,String>(); actionLists.put("map", items); }
    items.put(value, value);
    render();
  }
  @SimpleFunction(description="Add a PDF URL that is publicly reachable over HTTP/HTTPS.")
  public void AddPDF(String url) { addActionItem("pdf", url, url); }
  @SimpleFunction(description="Add a 360-degree spherical panorama image URL, preferably in 2:1 equirectangular format.")
  public void AddPanorama(String url) { addActionItem("panorama", url, url); }
  @SimpleFunction(description="Add a GLB, GLTF, or 3MF 3D model using an HTTP/HTTPS URL.")
  public void Add3DModel(String url) { addActionItem("model3d", url, url); }

  @SimpleFunction(description="Open the editor to assign a new action to the selected pin.")
  public void AddActionToSelectedPin() {
    PinData p=pins.get(selectedPinId);
    if(p==null){WhenError("NESSUN_PIN_SELEZIONATO","Select a pin first.");return;}
    if(p.actionType!=null && p.actionType.length()>0){WhenError("AZIONE_GIA_PRESENTE","This pin already has an action. Use ModifySelectedPinAction.");return;}
    apriEditorAzione(false);
  }

  @SimpleFunction(description="Open the editor with the selected pin's current action loaded for editing.")
  public void EditSelectedPinAction() {
    PinData p=pins.get(selectedPinId);
    if(p==null){WhenError("NESSUN_PIN_SELEZIONATO","Select a pin first.");return;}
    if(p.actionType==null || p.actionType.length()==0){WhenError("AZIONE_NON_PRESENTE","This pin has no action. Use AddActionToSelectedPin.");return;}
    apriEditorAzione(true);
  }

  private void apriEditorAzione(final boolean modifica) {
    if(webView==null){WhenError("WEBVIEWER_NON_VALIDO","Connect the WebViewer first.");return;}
    form.runOnUiThread(new Runnable(){public void run(){
      if(webView!=null)webView.evaluateJavascript("openActionEditor("+(modifica?"true":"false")+")",null);
    }});
  }

  private void salvaAzioneDalPopup(String pinId,String type,String title,String content) {
    PinData p=pins.get(pinId);
    if(p==null){WhenError("NESSUN_PIN_SELEZIONATO","The selected pin is no longer available.");return;}
    if(!"text".equals(type)&&!"bubble".equals(type)&&!"image".equals(type)&&!"link".equals(type)&&!"youtube".equals(type)&&!"spotify".equals(type)&&!"map".equals(type)&&!"pdf".equals(type)&&!"panorama".equals(type)&&!"model3d".equals(type)&&!"gallery".equals(type)&&!"imageText".equals(type)&&!"audio".equals(type)&&!"video".equals(type)&&!"excel".equals(type)&&!"sheet".equals(type)){WhenError("TIPO_AZIONE_NON_VALIDO","Action type non valido.");return;}
    if(content==null||content.trim().length()==0){WhenError("CONTENUTO_AZIONE_VUOTO","Enter the action content.");return;}
    p.actionType=type;
    p.actionTitle=title==null?"":title;
    p.actionContent=("image".equals(type)||"link".equals(type)||"youtube".equals(type)||"spotify".equals(type)||"map".equals(type)||"pdf".equals(type)||"panorama".equals(type)||"model3d".equals(type)||"gallery".equals(type)||"imageText".equals(type)||"audio".equals(type)||"video".equals(type)||"excel".equals(type)||"sheet".equals(type))?content.trim():content;
    render();
  }

  @SimpleFunction(description="Delete the currently selected pin.")
  public void DeleteSelectedPin() {
    if (selectedPinId.length() == 0 || !pins.containsKey(selectedPinId)) {
      selectedPinId = "";
      WhenError("NESSUN_PIN_SELEZIONATO", "Select a pin before deleting it.");
      return;
    }
    pins.remove(selectedPinId);
    selectedPinId = "";
    render();
  }

  @SimpleFunction(description="Delete all pins from the image.")
  public void ClearAllPins() { pins.clear(); selectedPinId = ""; render(); }

  @SimpleProperty(description="The current number of pins on the image.")
  public int PinCount() { return pins.size(); }

  @SimpleFunction(description="Export the image source, fit mode, and pins as versioned JSON.")
  public String ExportProject() {
    try {
      JSONObject root=new JSONObject(); root.put("version",1); root.put("image",imageSource); root.put("fit",fitMode);
      JSONArray array=new JSONArray();
      for (PinData p:pins.values()) {
        JSONObject o=new JSONObject(); o.put("id",p.id); o.put("x",p.x); o.put("y",p.y);
        o.put("color",p.color); o.put("size",p.size); o.put("visible",p.visible);
        o.put("actionType",p.actionType); o.put("actionTitle",p.actionTitle); o.put("actionContent",p.actionContent); array.put(o);
      }
      root.put("pins",array); return root.toString();
    } catch(Exception e) { WhenError("ESPORTAZIONE_FALLITA",e.getMessage()); return ""; }
  }

  @SimpleFunction(description="Returns the complete HTML document for the interactive image. Save it as an .html file with the App Inventor File component. Images should be reachable by the device opening the file, preferably through HTTP/HTTPS URLs.")
  public String ExportHTML() {
    try {
      return buildHtml(true);
    } catch(Exception e) {
      WhenError("ESPORTAZIONE_HTML_FALLITA", e.getMessage()==null?"Unable to generate the HTML document.":e.getMessage());
      return "";
    }
  }

  @SimpleFunction(description="Copy the complete generated interactive-image HTML document to the Android clipboard.")
  public void CopyHTMLToClipboard() {
    try {
      String html = buildHtml(true);
      ClipboardManager clipboard = (ClipboardManager) form.getSystemService(Activity.CLIPBOARD_SERVICE);
      if (clipboard == null) throw new Exception("Clipboard service is unavailable.");
      ClipData clip = ClipData.newPlainText("HTML immagine interattiva", html);
      clipboard.setPrimaryClip(clip);
      WhenHTMLCopied();
    } catch (Exception e) {
      WhenError("COPIA_HTML_FALLITA", e.getMessage()==null?"Unable to copy the HTML to the clipboard.":e.getMessage());
    }
  }

  @SimpleEvent(description="Fires when the HTML document has been copied to the Android clipboard.")
  public void WhenHTMLCopied() { EventDispatcher.dispatchEvent(this, "WhenHTMLCopied"); }

  @SimpleFunction(description="Open the Android file picker to save the generated HTML as an .html file. The default file name is interactive_image.html.")
  public void SaveHTMLFile() {
    try {
      pendingHtml = buildHtml(true);
      Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
      intent.addCategory(Intent.CATEGORY_OPENABLE);
      intent.setType("text/html");
      intent.putExtra(Intent.EXTRA_TITLE, "immagine_interattiva.html");
      if (saveHtmlRequestCode == 0) {
        saveHtmlRequestCode = form.registerForActivityResult(this);
      }
      form.startActivityForResult(intent, saveHtmlRequestCode);
    } catch (Exception e) {
      pendingHtml = "";
      WhenError("AVVIO_SALVATAGGIO_FALLITO", e.getMessage()==null?"Unable to open the save picker.":e.getMessage());
    }
  }

  @Override
  public void resultReturned(int requestCode, int resultCode, Intent data) {
    if (requestCode != saveHtmlRequestCode) return;
    if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
      pendingHtml = "";
      return;
    }
    Uri uri = data.getData();
    try {
      OutputStream output = form.getContentResolver().openOutputStream(uri, "wt");
      if (output == null) throw new Exception("Unable to open the selected file.");
      BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(output, Charset.forName("UTF-8")));
      writer.write(pendingHtml);
      writer.flush();
      writer.close();
      pendingHtml = "";
      WhenHTMLSaved(uri.toString());
    } catch (Exception e) {
      pendingHtml = "";
      WhenError("SCRITTURA_HTML_FALLITA", e.getMessage()==null?"Unable to write the HTML file.":e.getMessage());
    }
  }

  @SimpleEvent(description="Fires when the HTML file has been saved. Returns the URI of the created document.")
  public void WhenHTMLSaved(String uri) { EventDispatcher.dispatchEvent(this,"WhenHTMLSaved",uri); }

  @SimpleFunction(description="Import a JSON project previously created with ExportProject.")
  public void ImportProject(String json) {
    try {
      JSONObject root=new JSONObject(json);
      if (root.optInt("version",0)!=1) throw new Exception("Versione progetto non supportata.");
      String newImage=root.optString("image","");
      String newFit=root.optString("fit","contain");
      if (!newFit.equals("contain") && !newFit.equals("cover") && !newFit.equals("fill")) newFit="contain";
      LinkedHashMap<String,PinData> loaded=new LinkedHashMap<String,PinData>();
      JSONArray array=root.optJSONArray("pins");
      if (array!=null) for(int i=0;i<array.length();i++) {
        JSONObject o=array.getJSONObject(i);
        String id=o.getString("id"), color=o.optString("color",defaultPinColor);
        double x=o.getDouble("x"), y=o.getDouble("y"); int size=o.optInt("size",defaultPinSize);
        if (!validId(id)||!validPosition(x,y)||!isColor(color)||size<6||size>100) throw new Exception("Dati pin non validi.");
        PinData pin=new PinData(id,x,y,color,size,o.optBoolean("visible",true));
        pin.actionType=o.optString("actionType",""); pin.actionTitle=o.optString("actionTitle","");
        pin.actionContent=o.optString("actionContent",""); loaded.put(id,pin);
      }
      imageSource=newImage; fitMode=newFit; pins.clear(); pins.putAll(loaded); selectedPinId=""; render(); WhenProjectLoaded();
    } catch(Exception e) { WhenError("PROGETTO_NON_VALIDO",e.getMessage()==null?"Invalid JSON.":e.getMessage()); }
  }

  private String normalizeSource(String s) {
    if (s.startsWith("http://") || s.startsWith("https://") || s.startsWith("content://") ||
        s.startsWith("file://") || s.startsWith("data:")) return s;
    if (s.startsWith("/")) return "file://" + s;
    return "file:///android_asset/" + s;
  }

  private String generaIdPin() {
    String candidate;
    do { candidate = "pin" + nextPinSequence++; } while (pins.containsKey(candidate));
    return candidate;
  }

  private boolean validId(String id) { return id!=null && id.trim().length()>0 && id.length()<=128; }
  private boolean validPosition(double x,double y) { return !Double.isNaN(x)&&!Double.isInfinite(x)&&!Double.isNaN(y)&&!Double.isInfinite(y)&&x>=0&&x<=100&&y>=0&&y<=100; }
  private boolean isColor(String c) { return c!=null && c.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?"); }

  private void creaPinDaTocco(final double x, final double y) {
    if (!validPosition(x,y)) return;
    final String id=generaIdPin();
    pins.put(id,new PinData(id,x,y,defaultPinColor,defaultPinSize,true));
    selectedPinId=id;
    render();
    form.runOnUiThread(new Runnable(){public void run(){WhenPinSelected(id,x,y);}});
  }

  private void aggiornaPosizionePin(final String id, final double x, final double y) {
    if (!validPosition(x,y)) return;
    PinData p=pins.get(id); if(p==null)return;
    p.x=x; p.y=y; selectedPinId=id; WhenPinMoved(id,x,y);
  }

  private void render() {
    form.runOnUiThread(new Runnable() { public void run() {
      // Build the page on the UI thread, after all preceding block calls have
      // updated image, pins, and actionLists. This avoids loading a stale snapshot.
      if (webView!=null) {
        String html=buildHtml(false);
        String appOrigin="https://"+form.getPackageName().toLowerCase(Locale.US)+"/";
        webView.loadDataWithBaseURL(appOrigin,html,"text/html","UTF-8",null);
      }
    }});
  }

  private String buildHtml(final boolean exportedHtml) {
    String safeImage=escapeHtml(imageSource);
    StringBuilder data=new StringBuilder("[");
    boolean first=true;
    for(PinData p:pins.values()) {
      if(!first)data.append(","); first=false;
      String content=p.actionContent;
      data.append("{id:'").append(jsEscape(p.id)).append("',x:").append(p.x).append(",y:").append(p.y)
        .append(",color:'").append(p.color).append("',size:").append(p.size).append(",visible:").append(p.visible)
        .append(",actionType:'").append(jsEscape(p.actionType)).append("',actionTitle:'").append(jsEscape(p.actionTitle))
        .append("',actionContent:'").append(jsEscape(content)).append("'}");
    }
    data.append("]");
    StringBuilder h=new StringBuilder();
    h.append("<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=1'>");
    h.append("<style>*{box-sizing:border-box}html,body{margin:0;width:100%;height:100%;background:#151922;font-family:Arial,sans-serif;overflow:hidden}");
    h.append("#stage{position:relative;width:100%;height:100%;overflow:hidden;display:flex;align-items:center;justify-content:center}");
    h.append("#photo{display:block;max-width:100%;max-height:100%;width:100%;height:100%;object-fit:").append(fitMode).append("}");
    h.append("#pins{position:absolute;inset:0;pointer-events:none}.pin{position:absolute;transform:translate(-50%,-50%);display:flex;align-items:center;justify-content:center;border-radius:50%;border:2px solid white;box-shadow:0 2px 8px #0009;pointer-events:auto;padding:0;cursor:pointer;touch-action:none;user-select:none;color:white;font-family:Arial,sans-serif;font-weight:700;line-height:1;text-align:center;overflow:visible}.pin.has-action{border-radius:10px}.pin .pin-symbol{display:block;white-space:nowrap;line-height:1}.pin .pin-symbol.word{font-size:.52em;letter-spacing:-.4px}");
    h.append("#empty{color:#fff;text-align:center;padding:24px}");
    h.append("#actionShade{display:none;position:absolute;inset:0;z-index:20;align-items:center;justify-content:center;padding:8px;pointer-events:none}");
    h.append("#actionCard{position:relative;max-width:100%;width:max-content;min-width:0;max-height:calc(100% - 16px);overflow:auto;background:white;color:#222;border-radius:16px;padding:clamp(12px,3vw,18px);box-shadow:0 8px 30px #0008;pointer-events:auto}#actionBody{max-width:100%;overflow:auto}#actionCard iframe{max-width:100%}@media(max-width:520px){#actionShade{padding:8px}#actionCard{width:100%;max-width:100%;max-height:calc(100% - 16px);padding:14px}#actionCard h3{font-size:17px}#actionCard p{font-size:15px}#actionCard iframe{min-height:180px!important}#editorShade{padding:8px}#editorCard{width:100%;max-width:100%;max-height:calc(100% - 16px);padding:14px}#editorCard h3{font-size:18px}#editorCard textarea{min-height:88px}}");
    h.append("#actionCard h3{margin:0 34px 10px 0;font-size:19px}#actionCard p{white-space:pre-wrap;margin:0;font-size:16px;line-height:1.4}");
    h.append("#actionCard img{display:block;max-width:100%;max-height:58vh;object-fit:contain;border-radius:8px}#actionCard iframe{display:block;width:min(78vw,560px);height:min(44vw,315px);min-height:190px;border:0;border-radius:8px}#actionClose{position:absolute;right:9px;top:7px;border:0;background:#eee;border-radius:50%;width:30px;height:30px;font-size:20px}");
    h.append("#actionCard.bubble{border:3px solid #222;border-radius:22px;overflow:visible}#actionCard.bubble #actionBody{max-height:60vh;overflow:auto}#actionCard.bubble:after{content:'';position:absolute;width:22px;height:22px;background:white;border-right:3px solid #222;border-bottom:3px solid #222;left:var(--tail-x,28px);top:var(--tail-y,auto);transform:rotate(var(--tail-rot,45deg));z-index:1;pointer-events:none}");
    h.append("#editorShade{display:none;position:absolute;inset:0;background:#000b;z-index:30;align-items:center;justify-content:center;padding:16px}#editorCard{width:100%;max-width:440px;max-height:94%;overflow:auto;background:#fff;color:#222;border-radius:16px;padding:18px;box-shadow:0 8px 30px #0008}#editorCard h3{margin:0 0 14px;font-size:20px}#editorCard label{display:block;font-size:14px;font-weight:bold;margin:12px 0 5px}#editorCard select,#editorCard input,#editorCard textarea{width:100%;font:16px Arial,sans-serif;padding:10px;border:1px solid #bbb;border-radius:8px;background:#fff;color:#222}#editorCard textarea{min-height:110px;resize:vertical}#editorButtons{display:flex;gap:10px;margin-top:18px}#editorButtons button{flex:1;padding:11px;border:0;border-radius:9px;font-size:15px}#editorCancel{background:#eee;color:#222}#editorSave{background:#1976d2;color:white}</style></head><body><div id='stage'>");
    if(imageSource.length()>0) h.append("<img id='photo' src='").append(safeImage).append("' alt='Interactive image'>");
    else h.append("<div id='empty'>Choose an image using the SetImage block.</div>");
    h.append("<div id='pins'></div><div id='actionShade' onclick='event.stopPropagation()'><div id='actionCard' onclick='event.stopPropagation()'><button id='actionClose' onclick='closeAction(event)'>×</button><h3 id='actionTitle'></h3><div id='actionBody'></div></div></div>");
    h.append("<div id='editorShade' onclick='event.stopPropagation()'><div id='editorCard' onclick='event.stopPropagation()'><h3 id='editorHeading'>Pin action</h3><label for='editorType'>Action type</label><select id='editorType' onchange='updateEditorFields()'><option value='text'>Text</option><option value='bubble'>Speech bubble</option><option value='image'>Images</option><option value='link'>Links</option><option value='youtube'>YouTube</option><option value='spotify'>Spotify</option><option value='map'>Map</option><option value='pdf'>PDF</option><option value='panorama'>360° panorama</option><option value='model3d'>3D model</option><option value='gallery'>Photo gallery</option><option value='imageText'>Captioned image</option><option value='audio'>Audio</option><option value='video'>Video file</option><option value='excel'>Excel (XLS/XLSX)</option><option value='sheet'>Google Sheets</option></select><div id='editorFields'></div><div id='editorButtons'><button id='editorCancel' onclick='closeEditor()'>Cancel</button><button id='editorSave' onclick='saveEditor()'>Save</button></div></div></div></div><script>");
    h.append("const pinData=").append(data).append(";const fit='").append(fitMode).append("';let selectedPinId='").append(jsEscape(selectedPinId)).append("';let editingPinId='';");
    JSONObject listsJson = new JSONObject();
    try {
      for (Map.Entry<String,LinkedHashMap<String,String>> entry : actionLists.entrySet()) {
        JSONArray itemsJson = new JSONArray();
        for (Map.Entry<String,String> item : entry.getValue().entrySet()) {
          JSONObject itemJson = new JSONObject();
          itemJson.put("name", item.getKey());
          itemJson.put("url", item.getValue());
          itemsJson.put(itemJson);
        }
        listsJson.put(entry.getKey(), itemsJson);
      }
    } catch (Exception e) {
      WhenError("SERIALIZZAZIONE_LISTE_FALLITA", e.getMessage()==null?"Unable to pass the content lists to JavaScript.":e.getMessage());
    }
    // JSON valido anche con apostrofi, virgolette e caratteri speciali; '<' neutralizzato per evitare chiusure di script.
    h.append("const actionLists=").append(listsJson.toString().replace("<", "\\u003c")).append(";");
    h.append("let exportedPdfJsPromise=null;function ensureExportedPdfJs(){if(window.pdfjsLib)return Promise.resolve(window.pdfjsLib);if(exportedPdfJsPromise)return exportedPdfJsPromise;exportedPdfJsPromise=new Promise((resolve,reject)=>{const s=document.createElement('script');s.src='https://cdn.jsdelivr.net/npm/pdfjs-dist@3.11.174/legacy/build/pdf.min.js';s.onload=()=>{if(!window.pdfjsLib){reject(new Error('PDF.js non disponibile'));return;}pdfjsLib.GlobalWorkerOptions.workerSrc='https://cdn.jsdelivr.net/npm/pdfjs-dist@3.11.174/legacy/build/pdf.worker.min.js';resolve(pdfjsLib);};s.onerror=()=>reject(new Error('Impossibile caricare PDF.js dal CDN.'));document.head.appendChild(s);});return exportedPdfJsPromise;}function loadExportedPdf(url,viewer){ensureExportedPdfJs().then(lib=>{let source=url;if(/^https?:\\/\\//i.test(url)&&!/^https:\\/\\/proxy\\.cors\\.dev\\//i.test(url)){source='https://proxy.cors.dev/'+url;}return lib.getDocument({url:source,withCredentials:false,isEvalSupported:false}).promise;}).then(pdf=>{viewer.textContent='';let chain=Promise.resolve();for(let n=1;n<=pdf.numPages;n++){chain=chain.then(()=>pdf.getPage(n)).then(page=>{const base=page.getViewport({scale:1}),scale=Math.min(1.6,(viewer.clientWidth-16)/base.width),viewport=page.getViewport({scale:scale}),canvas=document.createElement('canvas'),ctx=canvas.getContext('2d');canvas.width=Math.floor(viewport.width);canvas.height=Math.floor(viewport.height);canvas.style.display='block';canvas.style.margin='0 auto 10px';canvas.style.maxWidth='100%';canvas.style.height='auto';viewer.appendChild(canvas);return page.render({canvasContext:ctx,viewport:viewport}).promise;});}return chain;}).catch(err=>{viewer.textContent='PDF error: '+(err&&err.message?err.message:String(err))+' Verifica URL, size del PDF (massimo 6 MiB con proxy gratuito) e disponibilità del server.';});}function closeAction(e){if(e)e.stopPropagation();const body=document.getElementById('actionBody');if(body){body.querySelectorAll('audio,video').forEach(m=>{try{m.pause();m.currentTime=0;}catch(x){}});body.querySelectorAll('iframe').forEach(f=>{try{f.src='about:blank';}catch(x){}});body.innerHTML='';}document.getElementById('actionShade').style.display='none';}function showAction(p){if(!p.actionType)return;const shade=document.getElementById('actionShade'),card=document.getElementById('actionCard'),title=document.getElementById('actionTitle'),body=document.getElementById('actionBody');title.textContent=(p.actionType==='text'||p.actionType==='bubble')?(p.actionTitle||''):'';title.style.display=(p.actionType==='text'||p.actionType==='bubble')&&!!p.actionTitle?'block':'none';body.innerHTML='';card.className='';if(p.actionType==='image'){const im=document.createElement('img');im.src=p.actionContent;im.alt=p.actionTitle||'Immagine associata al pin';body.appendChild(im);}else if(p.actionType==='imageText'){const im=document.createElement('img');im.src=p.actionContent;im.alt=p.actionTitle||'Immagine';body.appendChild(im);const caption=document.createElement('p');caption.textContent=p.actionTitle||'';caption.style.margin='10px 0 0';caption.style.textAlign='center';body.appendChild(caption);}else if(p.actionType==='gallery'){let photos=[];try{photos=JSON.parse(p.actionContent);}catch(e){}if(!Array.isArray(photos)||!photos.length){body.textContent='Gallery is empty.';}else{let index=0;const img=document.createElement('img'),bar=document.createElement('div'),prev=document.createElement('button'),next=document.createElement('button'),counter=document.createElement('span');img.style.maxWidth='100%';img.style.maxHeight='60vh';img.style.display='block';img.style.margin='auto';prev.textContent='‹';next.textContent='›';bar.style.display='flex';bar.style.alignItems='center';bar.style.justifyContent='space-between';bar.style.gap='16px';bar.style.padding='8px';function paint(){img.src=photos[index];counter.textContent=(index+1)+' / '+photos.length;prev.disabled=index===0;next.disabled=index===photos.length-1;}prev.onclick=()=>{if(index>0){index--;paint();}};next.onclick=()=>{if(index<photos.length-1){index++;paint();}};bar.appendChild(prev);bar.appendChild(counter);bar.appendChild(next);body.appendChild(img);body.appendChild(bar);paint();}}else if(p.actionType==='audio'){const audio=document.createElement('audio');audio.controls=true;audio.preload='metadata';audio.src=p.actionContent;audio.style.width='min(78vw,560px)';body.appendChild(audio);}else if(p.actionType==='video'){const video=document.createElement('video');video.controls=true;video.playsInline=true;video.preload='metadata';video.src=p.actionContent;video.style.display='block';video.style.width='min(88vw,760px)';video.style.maxWidth='100%';video.style.maxHeight='68vh';video.onerror=()=>{const msg=document.createElement('p');msg.textContent='Video not playable. Use a direct MP4 (H.264/AAC) or WebM URL; the server must allow HTTPS access and byte-range requests.';body.appendChild(msg);};body.appendChild(video);}else if(p.actionType==='excel'){const frame=document.createElement('iframe');frame.src='https://view.officeapps.live.com/op/embed.aspx?src='+encodeURIComponent(p.actionContent);frame.title='Foglio Excel';frame.style.width='min(88vw,760px)';frame.style.height='min(72vh,680px)';frame.style.minHeight='320px';frame.style.border='0';body.appendChild(frame);}else if(p.actionType==='sheet'){const frame=document.createElement('iframe');let target=p.actionContent;try{const u=new URL(target);if(u.hostname.includes('docs.google.com')&&u.pathname.includes('/spreadsheets/d/')){u.pathname=u.pathname.replace(/\\/edit(?:.*)?$/,'/preview');u.search='';target=u.toString();}}catch(e){}frame.src=target;frame.title='Foglio Google';frame.style.width='min(88vw,760px)';frame.style.height='min(72vh,680px)';frame.style.minHeight='320px';frame.style.border='0';body.appendChild(frame);}else if(p.actionType==='link'){const frame=document.createElement('iframe');frame.src=p.actionContent;frame.title=p.actionTitle||'Pagina web';frame.style.display='block';frame.style.width='min(78vw,560px)';frame.style.height='min(58vh,520px)';frame.style.minHeight='260px';frame.style.border='0';frame.style.borderRadius='8px';body.appendChild(frame);}else if(p.actionType==='youtube'||p.actionType==='spotify'){const frame=document.createElement('iframe');let u=p.actionContent;if(p.actionType==='youtube'){let id='';try{const parsed=new URL(u);if(parsed.hostname==='youtu.be')id=parsed.pathname.split('/').filter(Boolean)[0]||'';else if(parsed.hostname.includes('youtube.com'))id=parsed.searchParams.get('v')||((parsed.pathname.match(/\\/(?:embed|shorts)\\/([^/?]+)/)||[])[1]||'');}catch(e){}if(/^[A-Za-z0-9_-]{11}$/.test(id))u='https://www.youtube.com/embed/'+id+'?playsinline=1&origin='+encodeURIComponent(location.origin);else{u='about:blank';}}else{try{let sp=u.trim();let kind='',sid='';if(/^spotify:(track|album|playlist|episode|show):[A-Za-z0-9]+$/i.test(sp)){const m=sp.match(/^spotify:(track|album|playlist|episode|show):([A-Za-z0-9]+)$/i);kind=m[1].toLowerCase();sid=m[2];}else{const parsed=new URL(sp);if(parsed.hostname==='spotify.link'||parsed.hostname==='www.spotify.link'){u=sp;}else if(parsed.hostname==='open.spotify.com'||parsed.hostname==='www.open.spotify.com'){const parts=parsed.pathname.split('/').filter(Boolean);if(parts[0]&&/^intl-[a-z]{2}(?:-[a-z]{2})?$/i.test(parts[0]))parts.shift();if(parts[0]==='embed')parts.shift();if(parts.length>=2){kind=parts[0];sid=parts[1];}}}if(kind&&sid&&/^(track|album|playlist|episode|show)$/.test(kind)){u='https://open.spotify.com/embed/'+kind+'/'+sid;}else if(!/^https:\\/\\//i.test(u)){u='about:blank';}}catch(e){u='about:blank';}}frame.src=u;frame.referrerPolicy='strict-origin-when-cross-origin';frame.allow='autoplay; clipboard-write; encrypted-media; fullscreen; picture-in-picture';frame.allowFullscreen=true;body.appendChild(frame);}else if(p.actionType==='map'){const frame=document.createElement('iframe');let target=p.actionContent;if(!/^https?:\\/\\//i.test(target)){target='https://www.google.com/maps?q='+encodeURIComponent(target)+'&output=embed';}else if(target.includes('google.com/maps')&&!target.includes('/maps/embed')){try{const parsedMap=new URL(target);let place=parsedMap.searchParams.get('q')||parsedMap.searchParams.get('query')||'';if(!place){const m=parsedMap.pathname.match(/\\/maps\\/place\\/([^/]+)/);if(m)place=decodeURIComponent(m[1].replace(/\\+/g,' '));}if(place)target='https://www.google.com/maps?q='+encodeURIComponent(place)+'&output=embed';}catch(e){}}frame.src=target;frame.title='Map';frame.style.width='min(82vw,680px)';frame.style.height='min(68vh,620px)';frame.style.minHeight='280px';frame.style.border='0';frame.setAttribute('allowfullscreen','');body.appendChild(frame);}else if(p.actionType==='pdf'){const viewer=document.createElement('div');viewer.id='pdfViewer';viewer.style.width='min(88vw,760px)';viewer.style.height='min(72vh,680px)';viewer.style.minHeight='320px';viewer.style.overflow='auto';viewer.style.background='#555';viewer.style.padding='8px';viewer.style.boxSizing='border-box';viewer.textContent='Loading PDF...';viewer.style.color='white';viewer.style.textAlign='center';viewer.style.padding='24px';body.appendChild(viewer);if(window.ImageInteractiveBridge){ImageInteractiveBridge.loadPdf(p.id,p.actionContent);}else{loadExportedPdf(p.actionContent,viewer);}}else if(p.actionType==='panorama'){if(/\\.html?(?:[?#]|$)/i.test(p.actionContent)||p.actionContent.toLowerCase().includes('/tour')){const frame=document.createElement('iframe');frame.src=p.actionContent;frame.title='Tour virtuale 360°';frame.style.width='min(88vw,760px)';frame.style.height='min(72vh,680px)';frame.style.minHeight='320px';frame.style.border='0';frame.setAttribute('allowfullscreen','');body.appendChild(frame);}else{const viewer=document.createElement('div');viewer.id='panoramaViewer';viewer.style.width='min(82vw,680px)';viewer.style.height='min(65vh,560px)';viewer.style.minHeight='260px';body.appendChild(viewer);const css=document.createElement('link');css.rel='stylesheet';css.href='https://cdn.jsdelivr.net/npm/pannellum@2.5.6/build/pannellum.css';document.head.appendChild(css);const script=document.createElement('script');script.src='https://cdn.jsdelivr.net/npm/pannellum@2.5.6/build/pannellum.js';script.onload=()=>{if(window.pannellum)pannellum.viewer('panoramaViewer',{type:'equirectangular',panorama:p.actionContent,autoLoad:true});};document.head.appendChild(script);}}else if(p.actionType==='model3d'){const sf=p.actionContent.match(/(?:models|3d-models).*?([a-f0-9]{32})/i);if(p.actionContent.toLowerCase().indexOf('sketchfab.com')>=0&&sf){const frame=document.createElement('iframe');frame.src='https://sketchfab.com/models/'+sf[1]+'/embed';frame.title='3D model Sketchfab';frame.style.width='min(82vw,680px)';frame.style.height='min(65vh,560px)';frame.style.minHeight='260px';frame.style.border='0';frame.setAttribute('allow','autoplay; fullscreen; xr-spatial-tracking');frame.setAttribute('allowfullscreen','');body.appendChild(frame);}else{const model=document.createElement('model-viewer');model.setAttribute('src',p.actionContent);model.setAttribute('camera-controls','');model.setAttribute('auto-rotate','');model.setAttribute('ar','');model.style.width='min(82vw,680px)';model.style.height='min(65vh,560px)';model.style.minHeight='260px';body.appendChild(model);if(!customElements.get('model-viewer')){const script=document.createElement('script');script.type='module';script.src='https://unpkg.com/@google/model-viewer/dist/model-viewer.min.js';document.head.appendChild(script);}if(/\\.3mf(?:[?#]|$)/i.test(p.actionContent)){body.innerHTML='<p>The 3MF format is not directly supported by this viewer. Convert the model to GLB/GLTF to display it.</p>';}}}else if(p.actionType==='text'||p.actionType==='bubble'){const para=document.createElement('p');para.textContent=p.actionContent;if(p.actionType==='bubble')card.className='bubble';body.appendChild(para);}shade.style.display='flex';const pin=Array.from(document.querySelectorAll('.pin')).find(el=>el.dataset.pinId===p.id);const stage=document.getElementById('stage'),sr=stage.getBoundingClientRect(),pr=pin?pin.getBoundingClientRect():sr;const w=card.offsetWidth,h=card.offsetHeight,cr=card.getBoundingClientRect(),left=cr.left-sr.left,top=cr.top-sr.top;if(card.className==='bubble'&&pin){const px=pr.left-sr.left+pr.width/2-left,py=pr.top-sr.top+pr.height/2-top;let tx,ty,rot;if(py>h){tx=Math.max(14,Math.min(w-30,px-11));ty=h-11;rot=45;}else if(py<0){tx=Math.max(14,Math.min(w-30,px-11));ty=-11;rot=225;}else if(px>w){tx=w-11;ty=Math.max(14,Math.min(h-30,py-11));rot=135;}else{tx=-11;ty=Math.max(14,Math.min(h-30,py-11));rot=315;}card.style.setProperty('--tail-x',tx+'px');card.style.setProperty('--tail-y',ty+'px');card.style.setProperty('--tail-rot',rot+'deg');}}let pdfJsPromise=null;function ensurePdfJs(){if(window.pdfjsLib)return Promise.resolve(window.pdfjsLib);if(pdfJsPromise)return pdfJsPromise;pdfJsPromise=new Promise((resolve,reject)=>{const s=document.createElement('script');s.src='https://cdn.jsdelivr.net/npm/pdfjs-dist@3.11.174/legacy/build/pdf.min.js';s.onload=()=>{if(!window.pdfjsLib){reject(new Error('Libreria PDF.js non disponibile'));return;}pdfjsLib.GlobalWorkerOptions.workerSrc='https://cdn.jsdelivr.net/npm/pdfjs-dist@3.11.174/legacy/build/pdf.worker.min.js';resolve(pdfjsLib);};s.onerror=()=>reject(new Error('Could not load PDF.js from the CDN. Check your Internet connection.'));document.head.appendChild(s);});return pdfJsPromise;}function showPdfError(message){const v=document.getElementById('pdfViewer');if(v){v.textContent=String(message);v.style.color='white';v.style.padding='18px';}}function receivePdf(pinId,b64){const v=document.getElementById('pdfViewer');if(!v)return;ensurePdfJs().then(lib=>{const raw=atob(b64),bytes=new Uint8Array(raw.length);for(let i=0;i<raw.length;i++)bytes[i]=raw.charCodeAt(i);return lib.getDocument({data:bytes,isEvalSupported:false}).promise;}).then(pdf=>{v.innerHTML='';let chain=Promise.resolve();for(let n=1;n<=pdf.numPages;n++){chain=chain.then(()=>pdf.getPage(n)).then(page=>{const viewport=page.getViewport({scale:Math.min(1.6,(v.clientWidth-16)/page.getViewport({scale:1}).width)});const canvas=document.createElement('canvas'),ctx=canvas.getContext('2d');canvas.width=Math.floor(viewport.width);canvas.height=Math.floor(viewport.height);canvas.style.display='block';canvas.style.margin='0 auto 10px';canvas.style.maxWidth='100%';canvas.style.height='auto';v.appendChild(canvas);return page.render({canvasContext:ctx,viewport:viewport}).promise;});}return chain;}).catch(err=>showPdfError('PDF error: '+(err&&err.message?err.message:String(err))));}function updateEditorFields(){const t=document.getElementById('editorType').value,f=document.getElementById('editorFields');f.innerHTML='';if(t==='text'||t==='bubble'){f.innerHTML='<label for=editorTitle>Title (optional)</label><input id=editorTitle type=text><label for=editorContent>Text</label><textarea id=editorContent></textarea>';return;}if(t==='video'){f.innerHTML='<label for=editorContent>Direct video file URL (MP4/WebM/OGG)</label><input id=editorContent type=url placeholder='+'"'+"https://example.com/video.mp4"+'"'+ '>';return;}const items=actionLists[t]||[];if(!items.length){const counts=Object.keys(actionLists).map(k=>k+': '+((actionLists[k]||[]).length)).join(', ');f.innerHTML='<p>Nessun contenuto disponibile per '+t+'. Liste ricevute dalla pagina: '+(counts||'nessuna')+'.</p>';return;}f.innerHTML='<label for=editorChoice>Select content</label><select id=editorChoice '+(t==='gallery'?'multiple size=6':'')+'></select>'+(t==='gallery'?'<p>Select one or more photos (use CTRL or long-press, depending on your device).</p>':'');const sel=document.getElementById('editorChoice');items.forEach((it,i)=>{const o=document.createElement('option');o.value=String(i);o.textContent=it.name;sel.appendChild(o);});}function openActionEditor(edit){const p=pinData.find(x=>x.id===selectedPinId);if(!p)return;editingPinId=p.id;document.getElementById('editorHeading').textContent=edit?'Edit pin action':'Assign action to pin';document.getElementById('editorType').value=edit?(p.actionType||'text'):'text';updateEditorFields();if(edit){const title=document.getElementById('editorTitle'),content=document.getElementById('editorContent'),choice=document.getElementById('editorChoice');if(title)title.value=p.actionTitle||'';if(content)content.value=p.actionContent||'';if(choice){const items=actionLists[p.actionType]||[];if(p.actionType==='gallery'){let selected=[];try{selected=JSON.parse(p.actionContent);}catch(e){}Array.from(choice.options).forEach((o,i)=>{o.selected=selected.indexOf(items[i]&&items[i].url)>=0;});}else{const idx=items.findIndex(it=>it.url===p.actionContent);if(idx>=0)choice.value=String(idx);}}}document.getElementById('editorShade').style.display='flex';}function closeEditor(){document.getElementById('editorShade').style.display='none';}function saveEditor(){const t=document.getElementById('editorType').value,title=document.getElementById('editorTitle'),content=document.getElementById('editorContent'),choice=document.getElementById('editorChoice');let value=content?content.value.trim():'';let label=title?title.value:'';if(choice){const items=actionLists[t]||[];if(t==='gallery'){const chosen=Array.from(choice.selectedOptions).map(o=>items[Number(o.value)]).filter(Boolean);if(!chosen.length){alert('Select at least one photo.');return;}value=JSON.stringify(chosen.map(it=>it.url));label='Galleria ('+chosen.length+' foto)';}else{const item=items[Number(choice.value)];if(!item){alert('Select an available item.');return;}value=item.url;label=item.name;}}if(!value){alert('Enter the action content.');return;}if(window.ImageInteractiveBridge)ImageInteractiveBridge.onSaveAction(editingPinId,t,label,value);closeEditor();}function imageGeometry(){const img=document.getElementById('photo');const stage=document.getElementById('stage');if(!img||!img.naturalWidth||!stage)return null;const ir=img.getBoundingClientRect(),sr=stage.getBoundingClientRect();const w=ir.width,h=ir.height,iw=img.naturalWidth,ih=img.naturalHeight;let rw=w,rh=h;if(fit!=='fill'){const s=fit==='cover'?Math.max(w/iw,h/ih):Math.min(w/iw,h/ih);rw=iw*s;rh=ih*s;}return {left:ir.left-sr.left,top:ir.top-sr.top,rw:rw,rh:rh,ox:(w-rw)/2,oy:(h-rh)/2,stage:sr};}function coords(cx,cy){const g=imageGeometry();if(!g)return null;const px=cx-g.stage.left-g.left-g.ox,py=cy-g.stage.top-g.top-g.oy;if(px<0||py<0||px>g.rw||py>g.rh)return null;return {x:Math.max(0,Math.min(100,px/g.rw*100)),y:Math.max(0,Math.min(100,py/g.rh*100))};}function layout(){const layer=document.getElementById('pins');const g=imageGeometry();if(!g)return;layer.innerHTML='';");

    h.append("function pinSymbol(p){const icons={map:'📍',pdf:'PDF',image:'▧',link:'↗',youtube:'▶',spotify:'♫',panorama:'360',model3d:'3D',gallery:'▧',imageText:'▤',audio:'♫',video:'▶',excel:'▦',sheet:'▦',text:'T',bubble:'…'};return p.actionType? (icons[p.actionType]||'•'):'';}pinData.forEach(p=>{if(!p.visible)return;const b=document.createElement('button');b.className='pin'+(p.actionType?' has-action':'');b.addEventListener('click',e=>{e.stopPropagation();if(b.dataset.dragged==='1'){b.dataset.dragged='0';return;}showAction(p)});b.title=p.actionType?(p.actionTitle||p.actionType):p.id;b.dataset.pinId=p.id;b.style.width=p.size+'px';b.style.height=p.size+'px';b.style.background=p.color;const symbol=pinSymbol(p);if(symbol){const label=document.createElement('span');label.className='pin-symbol'+(/^[A-Za-z0-9]+$/.test(symbol)?' word':'');label.textContent=symbol;b.appendChild(label);}function place(x,y){const g=imageGeometry();if(g){b.style.left=(g.left+g.ox+g.rw*x/100)+'px';b.style.top=(g.top+g.oy+g.rh*y/100)+'px';}}place(p.x,p.y);let lastPosition={x:p.x,y:p.y},startPoint=null,didMove=false;b.addEventListener('pointerdown',e=>{e.preventDefault();e.stopPropagation();selectedPinId=p.id;dragging=b;lastPosition={x:p.x,y:p.y};startPoint={x:e.clientX,y:e.clientY};didMove=false;b.dataset.dragged='0';b.setPointerCapture(e.pointerId);if(window.ImageInteractiveBridge)ImageInteractiveBridge.onPinClick(p.id,p.x,p.y)});b.addEventListener('pointermove',e=>{if(dragging!==b)return;if(!didMove&&startPoint){const dx=e.clientX-startPoint.x,dy=e.clientY-startPoint.y;if(Math.sqrt(dx*dx+dy*dy)>5){didMove=true;b.dataset.dragged='1';}}if(!didMove)return;const q=coords(e.clientX,e.clientY);if(q){lastPosition=q;place(q.x,q.y);}});function finishDrag(e){if(dragging!==b)return;if(didMove){const q=coords(e.clientX,e.clientY);if(q)lastPosition=q;}dragging=null;if(didMove&&window.ImageInteractiveBridge)ImageInteractiveBridge.onPinMoved(p.id,lastPosition.x,lastPosition.y);startPoint=null;}b.addEventListener('pointerup',finishDrag);b.addEventListener('pointercancel',finishDrag);layer.appendChild(b);});}");
    h.append("document.getElementById('stage').addEventListener('click',function(e){if(e.target.closest('#editorShade')||e.target.closest('#actionShade'))return;const q=coords(e.clientX,e.clientY);if(!q)return;if(window.ImageInteractiveBridge)ImageInteractiveBridge.onPhotoTap(q.x,q.y);});");
    h.append("const img=document.getElementById('photo');if(img){img.onload=()=>{layout();if(window.ImageInteractiveBridge)ImageInteractiveBridge.onImageLoaded()};img.onerror=()=>{if(window.ImageInteractiveBridge)ImageInteractiveBridge.onImageError('Unable to load the image.');};}");
    h.append("window.addEventListener('resize',layout);setTimeout(layout,100);</script></body></html>");
    return h.toString();
  }

  private String escapeHtml(String s) { return s.replace("&","&amp;").replace("\"","&quot;").replace("'","&#39;").replace("<","&lt;").replace(">","&gt;"); }
  private String jsEscape(String s) { return s.replace("\\","\\\\").replace("'","\\'").replace("\n"," ").replace("\r"," "); }

  private void scaricaPdf(final String pinId, final String pdfUrl) {
    Thread worker = new Thread(new Runnable() {
      public void run() {
        HttpURLConnection connection = null;
        InputStream input = null;
        try {
          URL url = new URL(pdfUrl);
          if (!"https".equalsIgnoreCase(url.getProtocol()) && !"http".equalsIgnoreCase(url.getProtocol())) {
            throw new Exception("L'URL del PDF deve iniziare con http:// o https://.");
          }
          connection = (HttpURLConnection) url.openConnection();
          connection.setInstanceFollowRedirects(true);
          connection.setConnectTimeout(15000);
          connection.setReadTimeout(30000);
          connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) PhotoPins");
          connection.setRequestProperty("Accept", "application/pdf,*/*");
          int status = connection.getResponseCode();
          if (status < 200 || status >= 300) throw new Exception("Il server ha risposto HTTP " + status + ".");
          int declared = connection.getContentLength();
          if (declared > 20 * 1024 * 1024) throw new Exception("PDF troppo grande: limite 20 MB.");
          input = connection.getInputStream();
          ByteArrayOutputStream output = new ByteArrayOutputStream();
          byte[] buffer = new byte[8192];
          int count, total = 0;
          while ((count = input.read(buffer)) != -1) {
            total += count;
            if (total > 20 * 1024 * 1024) throw new Exception("PDF troppo grande: limite 20 MB.");
            output.write(buffer, 0, count);
          }
          if (total == 0) throw new Exception("The PDF file is empty.");
          final String encoded = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP);
          form.runOnUiThread(new Runnable() {
            public void run() {
              if (webView != null) webView.evaluateJavascript("receivePdf('" + jsEscape(pinId) + "','" + encoded + "')", null);
            }
          });
        } catch (final Exception error) {
          final String message = error.getMessage() == null ? "Download del PDF non riuscito." : error.getMessage();
          form.runOnUiThread(new Runnable() {
            public void run() {
              if (webView != null) webView.evaluateJavascript("showPdfError('" + jsEscape(message) + "')", null);
            }
          });
        } finally {
          try { if (input != null) input.close(); } catch (Exception ignored) {}
          if (connection != null) connection.disconnect();
        }
      }
    });
    worker.start();
  }

  private class PinBridge {
    @JavascriptInterface public void loadPdf(final String pinId, final String url) { scaricaPdf(pinId, url); }
    @JavascriptInterface public void onPinClick(final String id, final double x, final double y) {
      form.runOnUiThread(new Runnable(){public void run(){selectedPinId=id; WhenPinSelected(id,x,y);}});
    }
    @JavascriptInterface public void onPhotoTap(final double x, final double y) {
      form.runOnUiThread(new Runnable(){public void run(){WhenImageTapped(x,y); if(insertionMode) creaPinDaTocco(x,y);}});
    }
    @JavascriptInterface public void onPinMoved(final String id, final double x, final double y) {
      form.runOnUiThread(new Runnable(){public void run(){aggiornaPosizionePin(id,x,y);}});
    }
    @JavascriptInterface public void onSaveAction(final String pinId,final String type,final String title,final String content) {
      form.runOnUiThread(new Runnable(){public void run(){salvaAzioneDalPopup(pinId,type,title,content);}});
    }
    @JavascriptInterface public void onImageLoaded() {
      form.runOnUiThread(new Runnable(){public void run(){WhenImageLoaded();}});
    }
    @JavascriptInterface public void onImageError(final String message) {
      form.runOnUiThread(new Runnable(){public void run(){WhenError("IMMAGINE_NON_CARICATA",message);}});
    }
  }

  @SimpleEvent(description="Fires when a pin is selected. Returns its ID and image coordinates.")
  public void WhenPinSelected(String id,double x,double y) { EventDispatcher.dispatchEvent(this,"WhenPinSelected",id,x,y); }
  @SimpleEvent(description="Fires when the user finishes dragging a pin. Returns its ID and final coordinates.")
  public void WhenPinMoved(String id,double x,double y) { EventDispatcher.dispatchEvent(this,"WhenPinMoved",id,x,y); }
  @SimpleEvent(description="Fires when the user taps an area of the image that is not covered by a pin.")
  public void WhenImageTapped(double x, double y) { EventDispatcher.dispatchEvent(this,"WhenImageTapped",x,y); }
  @SimpleEvent(description="Fires when the image has finished loading in the WebViewer.")
  public void WhenImageLoaded() { EventDispatcher.dispatchEvent(this,"WhenImageLoaded"); }
  @SimpleEvent(description="Fires after a JSON project has been imported successfully.")
  public void WhenProjectLoaded() { EventDispatcher.dispatchEvent(this,"WhenProjectLoaded"); }
  @SimpleEvent(description="Reports an error code and a human-readable message.")
  public void WhenError(String errorCode,String errorMessage) { EventDispatcher.dispatchEvent(this,"WhenError",errorCode,errorMessage); }
}
