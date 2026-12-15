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
  version = 34,
  description = "Crea immagini interattive con pin tramite un WebViewer standard di App Inventor.",
  category = ComponentCategory.EXTENSION,
  nonVisible = true
)
@SimpleObject(external = true)
public class ImageInteractive extends AndroidNonvisibleComponent implements ActivityResultListener {
  private int saveHtmlRequestCode = 0;
  private String pendingHtml = "";
  private WebView webView;
  private String imageSource = "";
  private String fitMode = "contain";
  private String defaultPinColor = "#FFFFFF";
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

  @SimpleFunction(description="Collega il WebViewer già presente nella schermata. Chiamare una volta, ad esempio in Screen.Initialize.")
  public void ImpostaWebViewer(WebViewer viewer) {
    if (viewer == null || !(viewer.getView() instanceof WebView)) {
      webView = null;
      QuandoErrore("WEBVIEWER_NON_VALIDO", "Collega un componente WebViewer standard di App Inventor.");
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

  @SimpleFunction(description="Imposta la fotografia. Accetta un URL http/https, un URI content://, un percorso file o un asset dell'app.")
  public void ImpostaImmagine(String source) {
    if (source == null || source.trim().length() == 0) {
      QuandoErrore("IMMAGINE_NON_VALIDA", "Il percorso o URL dell'immagine è vuoto.");
      return;
    }
    imageSource = normalizeSource(source.trim());
    render();
  }

  @SimpleFunction(description="Rimuove la fotografia e i pin dalla visualizzazione.")
  public void CancellaImmagine() {
    imageSource = "";
    render();
  }

  @SimpleFunction(description="Imposta l'adattamento: Contieni, Riempi oppure Allunga.")
  public void AdattaImmagine(String modalita) {
    if (modalita == null) return;
    String m = modalita.trim().toLowerCase(Locale.US);
    if (m.equals("contieni") || m.equals("contain")) fitMode = "contain";
    else if (m.equals("riempi") || m.equals("cover")) fitMode = "cover";
    else if (m.equals("allunga") || m.equals("fill")) fitMode = "fill";
    else {
      QuandoErrore("MODALITA_NON_VALIDA", "Usa Contieni, Riempi oppure Allunga.");
      return;
    }
    render();
  }



  @SimpleFunction(description="Attiva o disattiva la modalità di inserimento dei pin. Disattivata all'avvio.")
  public void ModalitaInserimentoPin(boolean attiva) { insertionMode = attiva; }

  @SimpleFunction(description="Modifica colore e dimensione del pin selezionato.")
  public void ModificaPinSelezionato(String colore, int dimensione) {
    PinData p = pins.get(selectedPinId);
    if (p == null) { QuandoErrore("NESSUN_PIN_SELEZIONATO", "Tocca prima il pin da modificare."); return; }
    if (!isColor(colore) || dimensione < 6 || dimensione > 100) {
      QuandoErrore("STILE_NON_VALIDO", "Colore esadecimale non valido o dimensione fuori dall'intervallo 6-100 dp."); return;
    }
    p.color=colore; p.size=dimensione; render();
  }

  // Registra una voce alla volta usando nome e URL separati.
  private void addActionItem(String category, String name, String url) {
    String n = name == null ? "" : name.trim();
    String u = url == null ? "" : url.trim();
    if (n.length() == 0 || u.length() == 0) {
      QuandoErrore("CONTENUTO_NON_VALIDO", "Nome e URL non possono essere vuoti.");
      return;
    }
    if (!(u.startsWith("http://") || u.startsWith("https://"))) {
      QuandoErrore("URL_NON_VALIDO", "Sono accettati URL http:// e https://.");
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

  private void clearActionItems(String category) {
    actionLists.put(category, new LinkedHashMap<String,String>());
    render();
  }

  @SimpleFunction(description="Aggiunge un URL immagine alla categoria Images. Ogni chiamata aggiunge una voce.")
  public void AggiungiImmagine(String url) { addActionItem("image", url, url); }
  @SimpleFunction(description="Aggiunge un URL alla categoria Links. Ogni chiamata aggiunge una voce.")
  public void AggiungiLink(String url) { addActionItem("link", url, url); }
  @SimpleFunction(description="Aggiunge un URL YouTube alla categoria YouTube. Ogni chiamata aggiunge una voce.")
  public void AggiungiYouTube(String url) { addActionItem("youtube", url, url); }
  @SimpleFunction(description="Aggiunge un URL Spotify alla categoria Spotify. Ogni chiamata aggiunge una voce.")
  public void AggiungiSpotify(String url) { addActionItem("spotify", url, url); }
  @SimpleFunction(description="Aggiunge una foto alla galleria del pin. Ripetere il blocco per ogni foto.")
  public void AggiungiFotoGalleria(String url) { addActionItem("gallery", url, url); }
  @SimpleFunction(description="Aggiunge un'immagine con didascalia. Parametri: URL immagine e testo.")
  public void AggiungiImmagineConTesto(String url, String testo) {
    String u=url==null?"":url.trim(), t=testo==null?"":testo.trim();
    if(u.length()==0||t.length()==0){QuandoErrore("CONTENUTO_NON_VALIDO","Inserisci URL immagine e didascalia.");return;}
    if(!(u.startsWith("http://")||u.startsWith("https://"))){QuandoErrore("URL_NON_VALIDO","L'immagine deve avere un URL http:// o https://.");return;}
    LinkedHashMap<String,String> items=actionLists.get("imageText");
    if(items==null){items=new LinkedHashMap<String,String>();actionLists.put("imageText",items);}
    items.put(t,u);render();
  }
  @SimpleFunction(description="Aggiunge un file audio MP3, M4A, OGG o WAV tramite URL.")
  public void AggiungiAudio(String url) { addActionItem("audio", url, url); }
  @SimpleFunction(description="Aggiunge un file Excel XLS o XLSX pubblico tramite URL.")
  public void AggiungiExcel(String url) { addActionItem("excel", url, url); }
  @SimpleFunction(description="Aggiunge un foglio Google. Usa il link di condivisione o di pubblicazione.")
  public void AggiungiFoglioGoogle(String url) { addActionItem("sheet", url, url); }

  @SimpleFunction(description="Svuota la lista Images.")
  public void CancellaListaImages() { clearActionItems("image"); }
  @SimpleFunction(description="Svuota la lista Links.")
  public void CancellaListaLinks() { clearActionItems("link"); }
  @SimpleFunction(description="Svuota la lista YouTube.")
  public void CancellaListaYouTube() { clearActionItems("youtube"); }
  @SimpleFunction(description="Svuota la lista Spotify.")
  public void CancellaListaSpotify() { clearActionItems("spotify"); }
  @SimpleFunction(description="Svuota la galleria fotografica.")
  public void CancellaListaGalleria() { clearActionItems("gallery"); }
  @SimpleFunction(description="Svuota la lista immagini con testo.")
  public void CancellaListaImmaginiConTesto() { clearActionItems("imageText"); }
  @SimpleFunction(description="Svuota la lista audio.")
  public void CancellaListaAudio() { clearActionItems("audio"); }
  @SimpleFunction(description="Svuota la lista Excel.")
  public void CancellaListaExcel() { clearActionItems("excel"); }
  @SimpleFunction(description="Svuota la lista Fogli Google.")
  public void CancellaListaFogliGoogle() { clearActionItems("sheet"); }
  @SimpleFunction(description="Aggiunge un URL Google Maps Embed. Ogni chiamata aggiunge una voce.")
  public void AggiungiMappa(String url) {
    String value = url == null ? "" : url.trim();
    if (value.length() == 0) { QuandoErrore("CONTENUTO_NON_VALIDO", "Indirizzo o URL della mappa vuoto."); return; }
    LinkedHashMap<String,String> items = actionLists.get("map");
    if (items == null) { items = new LinkedHashMap<String,String>(); actionLists.put("map", items); }
    items.put(value, value);
    render();
  }
  @SimpleFunction(description="Aggiunge un URL PDF raggiungibile via HTTP/HTTPS.")
  public void AggiungiPDF(String url) { addActionItem("pdf", url, url); }
  @SimpleFunction(description="Aggiunge l'URL di una foto panoramica sferica 360 gradi, preferibilmente equirettangolare 2:1.")
  public void AggiungiPanoramica(String url) { addActionItem("panorama", url, url); }
  @SimpleFunction(description="Aggiunge un modello 3D GLB, GLTF o 3MF tramite URL HTTP/HTTPS.")
  public void AggiungiModello3D(String url) { addActionItem("model3d", url, url); }
  @SimpleFunction(description="Svuota la lista Mappe.")
  public void CancellaListaMappe() { clearActionItems("map"); }
  @SimpleFunction(description="Svuota la lista PDF.")
  public void CancellaListaPDF() { clearActionItems("pdf"); }
  @SimpleFunction(description="Svuota la lista Panoramiche.")
  public void CancellaListaPanoramiche() { clearActionItems("panorama"); }
  @SimpleFunction(description="Svuota la lista Modelli 3D.")
  public void CancellaListaModelli3D() { clearActionItems("model3d"); }

  @SimpleFunction(description="Apre il popup per associare una nuova azione al pin selezionato.")
  public void AssociaAzioneAlPinSelezionato() {
    PinData p=pins.get(selectedPinId);
    if(p==null){QuandoErrore("NESSUN_PIN_SELEZIONATO","Seleziona prima un pin.");return;}
    if(p.actionType!=null && p.actionType.length()>0){QuandoErrore("AZIONE_GIA_PRESENTE","Il pin ha già un'azione. Usa ModificaAzionePinSelezionato.");return;}
    apriEditorAzione(false);
  }

  @SimpleFunction(description="Apre il popup precompilato per modificare l'azione del pin selezionato.")
  public void ModificaAzionePinSelezionato() {
    PinData p=pins.get(selectedPinId);
    if(p==null){QuandoErrore("NESSUN_PIN_SELEZIONATO","Seleziona prima un pin.");return;}
    if(p.actionType==null || p.actionType.length()==0){QuandoErrore("AZIONE_NON_PRESENTE","Il pin non ha un'azione. Usa AssociaAzioneAlPinSelezionato.");return;}
    apriEditorAzione(true);
  }

  private void apriEditorAzione(final boolean modifica) {
    if(webView==null){QuandoErrore("WEBVIEWER_NON_VALIDO","Collega prima il WebViewer.");return;}
    form.runOnUiThread(new Runnable(){public void run(){
      if(webView!=null)webView.evaluateJavascript("openActionEditor("+(modifica?"true":"false")+")",null);
    }});
  }

  private void salvaAzioneDalPopup(String pinId,String type,String title,String content) {
    PinData p=pins.get(pinId);
    if(p==null){QuandoErrore("NESSUN_PIN_SELEZIONATO","Il pin selezionato non è più disponibile.");return;}
    if(!"text".equals(type)&&!"bubble".equals(type)&&!"image".equals(type)&&!"link".equals(type)&&!"youtube".equals(type)&&!"spotify".equals(type)&&!"map".equals(type)&&!"pdf".equals(type)&&!"panorama".equals(type)&&!"model3d".equals(type)&&!"gallery".equals(type)&&!"imageText".equals(type)&&!"audio".equals(type)&&!"excel".equals(type)&&!"sheet".equals(type)){QuandoErrore("TIPO_AZIONE_NON_VALIDO","Tipo di azione non valido.");return;}
    if(content==null||content.trim().length()==0){QuandoErrore("CONTENUTO_AZIONE_VUOTO","Inserisci il contenuto dell'azione.");return;}
    p.actionType=type;
    p.actionTitle=title==null?"":title;
    p.actionContent=("image".equals(type)||"link".equals(type)||"youtube".equals(type)||"spotify".equals(type)||"map".equals(type)||"pdf".equals(type)||"panorama".equals(type)||"model3d".equals(type)||"gallery".equals(type)||"imageText".equals(type)||"audio".equals(type)||"excel".equals(type)||"sheet".equals(type))?content.trim():content;
    render();
  }

  @SimpleFunction(description="Rimuove l'azione associata al pin indicato.")
  public void RimuoviAzioneDalPin(String id) {
    PinData p=pins.get(id);
    if(p==null){QuandoErrore("PIN_NON_TROVATO","ID del pin non trovato.");return;}
    p.actionType=""; p.actionTitle=""; p.actionContent=""; render();
  }

  @SimpleFunction(description="Elimina il pin selezionato.")
  public void EliminaPinSelezionato() {
    if (selectedPinId.length() == 0 || !pins.containsKey(selectedPinId)) {
      selectedPinId = "";
      QuandoErrore("NESSUN_PIN_SELEZIONATO", "Tocca prima il pin da eliminare.");
      return;
    }
    pins.remove(selectedPinId);
    selectedPinId = "";
    render();
  }

  @SimpleFunction(description="Elimina tutti i pin.")
  public void CancellaPin() { pins.clear(); selectedPinId = ""; render(); }

  @SimpleProperty(description="Numero attuale di pin presenti nell'immagine.")
  public int NumeroPin() { return pins.size(); }

  @SimpleFunction(description="Esporta immagine, modalità e pin in un JSON versionato.")
  public String EsportaProgetto() {
    try {
      JSONObject root=new JSONObject(); root.put("version",1); root.put("image",imageSource); root.put("fit",fitMode);
      JSONArray array=new JSONArray();
      for (PinData p:pins.values()) {
        JSONObject o=new JSONObject(); o.put("id",p.id); o.put("x",p.x); o.put("y",p.y);
        o.put("color",p.color); o.put("size",p.size); o.put("visible",p.visible);
        o.put("actionType",p.actionType); o.put("actionTitle",p.actionTitle); o.put("actionContent",p.actionContent); array.put(o);
      }
      root.put("pins",array); return root.toString();
    } catch(Exception e) { QuandoErrore("ESPORTAZIONE_FALLITA",e.getMessage()); return ""; }
  }

  @SimpleFunction(description="Restituisce il codice HTML completo dell'immagine interattiva, pronto per essere salvato in un file .html con il componente File di App Inventor. Le immagini devono essere raggiungibili dal dispositivo che apre il file, preferibilmente tramite URL http/https.")
  public String EsportaHTML() {
    try {
      return buildHtml(true);
    } catch(Exception e) {
      QuandoErrore("ESPORTAZIONE_HTML_FALLITA", e.getMessage()==null?"Impossibile generare il documento HTML.":e.getMessage());
      return "";
    }
  }

  @SimpleFunction(description="Copia negli appunti Android il codice HTML completo generato per l'immagine interattiva.")
  public void SalvaHTMLToClipboard() {
    try {
      String html = buildHtml(true);
      ClipboardManager clipboard = (ClipboardManager) form.getSystemService(Activity.CLIPBOARD_SERVICE);
      if (clipboard == null) throw new Exception("Servizio appunti non disponibile.");
      ClipData clip = ClipData.newPlainText("HTML immagine interattiva", html);
      clipboard.setPrimaryClip(clip);
      QuandoHTMLCopiato();
    } catch (Exception e) {
      QuandoErroreEsportazione("COPIA_HTML_FALLITA", e.getMessage()==null?"Impossibile copiare l'HTML negli appunti.":e.getMessage());
    }
  }

  @SimpleEvent(description="Si verifica quando il codice HTML è stato copiato negli appunti Android.")
  public void QuandoHTMLCopiato() { EventDispatcher.dispatchEvent(this, "QuandoHTMLCopiato"); }

  @SimpleFunction(description="Apre il selettore Android per salvare l'HTML generato come file .html. Se il nome è vuoto usa immagine_interattiva.html.")
  public void SalvaHTML() {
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
      QuandoErroreEsportazione("AVVIO_SALVATAGGIO_FALLITO", e.getMessage()==null?"Impossibile aprire il selettore di salvataggio.":e.getMessage());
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
      if (output == null) throw new Exception("Impossibile aprire il file selezionato.");
      BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(output, Charset.forName("UTF-8")));
      writer.write(pendingHtml);
      writer.flush();
      writer.close();
      pendingHtml = "";
      QuandoHTMLSalvato(uri.toString());
    } catch (Exception e) {
      pendingHtml = "";
      QuandoErroreEsportazione("SCRITTURA_HTML_FALLITA", e.getMessage()==null?"Impossibile scrivere il file HTML.":e.getMessage());
    }
  }

  @SimpleEvent(description="Si verifica quando il file HTML è stato salvato. Restituisce l'URI del documento creato.")
  public void QuandoHTMLSalvato(String uri) { EventDispatcher.dispatchEvent(this,"QuandoHTMLSalvato",uri); }

  @SimpleEvent(description="Segnala un errore durante il salvataggio del file HTML.")
  public void QuandoErroreEsportazione(String codice,String messaggio) { EventDispatcher.dispatchEvent(this,"QuandoErroreEsportazione",codice,messaggio); }

  @SimpleFunction(description="Importa un progetto JSON precedentemente ottenuto con EsportaProgetto.")
  public void ImportaProgetto(String json) {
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
      imageSource=newImage; fitMode=newFit; pins.clear(); pins.putAll(loaded); selectedPinId=""; render(); QuandoProgettoCaricato();
    } catch(Exception e) { QuandoErrore("PROGETTO_NON_VALIDO",e.getMessage()==null?"JSON non valido.":e.getMessage()); }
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
    form.runOnUiThread(new Runnable(){public void run(){QuandoPinSelezionato(id,x,y);}});
  }

  private void aggiornaPosizionePin(final String id, final double x, final double y) {
    if (!validPosition(x,y)) return;
    PinData p=pins.get(id); if(p==null)return;
    p.x=x; p.y=y; selectedPinId=id; QuandoPinSpostato(id,x,y);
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
      if(exportedHtml && "pdf".equals(p.actionType)) {
        try {
          content=downloadPdfForExport(content);
        } catch(Exception e) {
          // Il PDF non incorporato resta come URL: non bloccare esportazione, salvataggio o clipboard.
          content=p.actionContent;
          QuandoErroreEsportazione("PDF_NON_INCORPORATO",
            "Il PDF del pin " + p.id + " non è stato incorporato nell'HTML: " +
            (e.getMessage()==null?"errore di download":e.getMessage()) +
            ". L'HTML viene comunque generato; il PDF esterno potrebbe richiedere accesso CORS.");
        }
      }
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
    h.append("#actionShade{display:none;position:absolute;inset:0;z-index:20;pointer-events:none}");
    h.append("#actionCard{position:absolute;max-width:92%;width:max-content;max-height:78%;overflow:auto;background:white;color:#222;border-radius:16px;padding:18px;box-shadow:0 8px 30px #0008;pointer-events:auto}");
    h.append("#actionCard h3{margin:0 34px 10px 0;font-size:19px}#actionCard p{white-space:pre-wrap;margin:0;font-size:16px;line-height:1.4}");
    h.append("#actionCard img{display:block;max-width:100%;max-height:58vh;object-fit:contain;border-radius:8px}#actionCard iframe{display:block;width:min(78vw,560px);height:min(44vw,315px);min-height:190px;border:0;border-radius:8px}#actionClose{position:absolute;right:9px;top:7px;border:0;background:#eee;border-radius:50%;width:30px;height:30px;font-size:20px}");
    h.append("#actionCard.bubble{border:3px solid #222;border-radius:22px}#actionCard.bubble:after{content:'';position:absolute;width:22px;height:22px;background:white;border-right:3px solid #222;border-bottom:3px solid #222;left:var(--tail-x,28px);top:var(--tail-y,auto);transform:rotate(var(--tail-rot,45deg))}");
    h.append("#editorShade{display:none;position:absolute;inset:0;background:#000b;z-index:30;align-items:center;justify-content:center;padding:16px}#editorCard{width:100%;max-width:440px;max-height:94%;overflow:auto;background:#fff;color:#222;border-radius:16px;padding:18px;box-shadow:0 8px 30px #0008}#editorCard h3{margin:0 0 14px;font-size:20px}#editorCard label{display:block;font-size:14px;font-weight:bold;margin:12px 0 5px}#editorCard select,#editorCard input,#editorCard textarea{width:100%;font:16px Arial,sans-serif;padding:10px;border:1px solid #bbb;border-radius:8px;background:#fff;color:#222}#editorCard textarea{min-height:110px;resize:vertical}#editorButtons{display:flex;gap:10px;margin-top:18px}#editorButtons button{flex:1;padding:11px;border:0;border-radius:9px;font-size:15px}#editorCancel{background:#eee;color:#222}#editorSave{background:#1976d2;color:white}</style></head><body><div id='stage'>");
    if(imageSource.length()>0) h.append("<img id='photo' src='").append(safeImage).append("' alt='Immagine interattiva'>");
    else h.append("<div id='empty'>Seleziona un'immagine con il blocco ImpostaImmagine.</div>");
    h.append("<div id='pins'></div><div id='actionShade' onclick='event.stopPropagation()'><div id='actionCard' onclick='event.stopPropagation()'><button id='actionClose' onclick='closeAction(event)'>×</button><h3 id='actionTitle'></h3><div id='actionBody'></div></div></div>");
    h.append("<div id='editorShade' onclick='event.stopPropagation()'><div id='editorCard' onclick='event.stopPropagation()'><h3 id='editorHeading'>Azione del pin</h3><label for='editorType'>Tipo di azione</label><select id='editorType' onchange='updateEditorFields()'><option value='text'>Testo</option><option value='bubble'>Vignetta</option><option value='image'>Images</option><option value='link'>Links</option><option value='youtube'>YouTube</option><option value='spotify'>Spotify</option><option value='map'>Mappa</option><option value='pdf'>PDF</option><option value='panorama'>Foto panoramica 360°</option><option value='model3d'>Modello 3D</option><option value='gallery'>Galleria fotografica</option><option value='imageText'>Immagine con testo</option><option value='audio'>Audio</option><option value='excel'>Excel (XLS/XLSX)</option><option value='sheet'>Fogli Google</option></select><div id='editorFields'></div><div id='editorButtons'><button id='editorCancel' onclick='closeEditor()'>Annulla</button><button id='editorSave' onclick='saveEditor()'>Salva</button></div></div></div></div><script>");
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
      QuandoErrore("SERIALIZZAZIONE_LISTE_FALLITA", e.getMessage()==null?"Impossibile trasferire le liste al JavaScript.":e.getMessage());
    }
    // JSON valido anche con apostrofi, virgolette e caratteri speciali; '<' neutralizzato per evitare chiusure di script.
    h.append("const actionLists=").append(listsJson.toString().replace("<", "\\u003c")).append(";");
    h.append("let exportedPdfJsPromise=null;function ensureExportedPdfJs(){if(window.pdfjsLib)return Promise.resolve(window.pdfjsLib);if(exportedPdfJsPromise)return exportedPdfJsPromise;exportedPdfJsPromise=new Promise((resolve,reject)=>{const s=document.createElement('script');s.src='https://cdn.jsdelivr.net/npm/pdfjs-dist@3.11.174/legacy/build/pdf.min.js';s.onload=()=>{if(!window.pdfjsLib){reject(new Error('PDF.js non disponibile'));return;}pdfjsLib.GlobalWorkerOptions.workerSrc='https://cdn.jsdelivr.net/npm/pdfjs-dist@3.11.174/legacy/build/pdf.worker.min.js';resolve(pdfjsLib);};s.onerror=()=>reject(new Error('Impossibile caricare PDF.js dal CDN.'));document.head.appendChild(s);});return exportedPdfJsPromise;}function loadExportedPdf(url,viewer){ensureExportedPdfJs().then(lib=>{if(url.indexOf('data:application/pdf;base64,')===0){const raw=atob(url.substring(url.indexOf(',')+1)),bytes=new Uint8Array(raw.length);for(let i=0;i<raw.length;i++)bytes[i]=raw.charCodeAt(i);return lib.getDocument({data:bytes}).promise;}return lib.getDocument({url:url}).promise;}).then(pdf=>{viewer.textContent='';let chain=Promise.resolve();for(let n=1;n<=pdf.numPages;n++){chain=chain.then(()=>pdf.getPage(n)).then(page=>{const base=page.getViewport({scale:1}),scale=Math.min(1.6,(viewer.clientWidth-16)/base.width),viewport=page.getViewport({scale:scale}),canvas=document.createElement('canvas'),ctx=canvas.getContext('2d');canvas.width=Math.floor(viewport.width);canvas.height=Math.floor(viewport.height);canvas.style.display='block';canvas.style.margin='0 auto 10px';canvas.style.maxWidth='100%';canvas.style.height='auto';viewer.appendChild(canvas);return page.render({canvasContext:ctx,viewport:viewport}).promise;});}return chain;}).catch(err=>{viewer.textContent='Errore PDF: '+(err&&err.message?err.message:String(err))+' Verifica che il server consenta l accesso CORS.';});}");
    h.append("function closeAction(e){if(e)e.stopPropagation();document.getElementById('actionShade').style.display='none';}function showAction(p){if(!p.actionType)return;const shade=document.getElementById('actionShade'),card=document.getElementById('actionCard'),title=document.getElementById('actionTitle'),body=document.getElementById('actionBody');title.textContent=(p.actionType==='text'||p.actionType==='bubble')?(p.actionTitle||''):'';title.style.display=(p.actionType==='text'||p.actionType==='bubble')&&!!p.actionTitle?'block':'none';body.innerHTML='';card.className='';if(p.actionType==='image'){const im=document.createElement('img');im.src=p.actionContent;im.alt=p.actionTitle||'Immagine associata al pin';body.appendChild(im);}else if(p.actionType==='imageText'){const im=document.createElement('img');im.src=p.actionContent;im.alt=p.actionTitle||'Immagine';body.appendChild(im);const caption=document.createElement('p');caption.textContent=p.actionTitle||'';caption.style.margin='10px 0 0';caption.style.textAlign='center';body.appendChild(caption);}else if(p.actionType==='gallery'){let photos=[];try{photos=JSON.parse(p.actionContent);}catch(e){}if(!Array.isArray(photos)||!photos.length){body.textContent='Galleria vuota.';}else{let index=0;const img=document.createElement('img'),bar=document.createElement('div'),prev=document.createElement('button'),next=document.createElement('button'),counter=document.createElement('span');img.style.maxWidth='100%';img.style.maxHeight='60vh';img.style.display='block';img.style.margin='auto';prev.textContent='‹';next.textContent='›';bar.style.display='flex';bar.style.alignItems='center';bar.style.justifyContent='space-between';bar.style.gap='16px';bar.style.padding='8px';function paint(){img.src=photos[index];counter.textContent=(index+1)+' / '+photos.length;prev.disabled=index===0;next.disabled=index===photos.length-1;}prev.onclick=()=>{if(index>0){index--;paint();}};next.onclick=()=>{if(index<photos.length-1){index++;paint();}};bar.appendChild(prev);bar.appendChild(counter);bar.appendChild(next);body.appendChild(img);body.appendChild(bar);paint();}}else if(p.actionType==='audio'){const audio=document.createElement('audio');audio.controls=true;audio.preload='metadata';audio.src=p.actionContent;audio.style.width='min(78vw,560px)';body.appendChild(audio);}else if(p.actionType==='excel'){const frame=document.createElement('iframe');frame.src='https://view.officeapps.live.com/op/embed.aspx?src='+encodeURIComponent(p.actionContent);frame.title='Foglio Excel';frame.style.width='min(88vw,760px)';frame.style.height='min(72vh,680px)';frame.style.minHeight='320px';frame.style.border='0';body.appendChild(frame);}else if(p.actionType==='sheet'){const frame=document.createElement('iframe');let target=p.actionContent;try{const u=new URL(target);if(u.hostname.includes('docs.google.com')&&u.pathname.includes('/spreadsheets/d/')){u.pathname=u.pathname.replace(/\\/edit(?:.*)?$/,'/preview');u.search='';target=u.toString();}}catch(e){}frame.src=target;frame.title='Foglio Google';frame.style.width='min(88vw,760px)';frame.style.height='min(72vh,680px)';frame.style.minHeight='320px';frame.style.border='0';body.appendChild(frame);}else if(p.actionType==='link'){const frame=document.createElement('iframe');frame.src=p.actionContent;frame.title=p.actionTitle||'Pagina web';frame.style.display='block';frame.style.width='min(78vw,560px)';frame.style.height='min(58vh,520px)';frame.style.minHeight='260px';frame.style.border='0';frame.style.borderRadius='8px';body.appendChild(frame);}else if(p.actionType==='youtube'||p.actionType==='spotify'){const frame=document.createElement('iframe');let u=p.actionContent;if(p.actionType==='youtube'){let id='';try{const parsed=new URL(u);if(parsed.hostname==='youtu.be')id=parsed.pathname.split('/').filter(Boolean)[0]||'';else if(parsed.hostname.includes('youtube.com'))id=parsed.searchParams.get('v')||((parsed.pathname.match(/\\/(?:embed|shorts)\\/([^/?]+)/)||[])[1]||'');}catch(e){}if(/^[A-Za-z0-9_-]{11}$/.test(id))u='https://www.youtube.com/embed/'+id+'?playsinline=1&origin='+encodeURIComponent(location.origin);else{u='about:blank';}}else{u=u.replace('open.spotify.com/','open.spotify.com/embed/');}frame.src=u;frame.referrerPolicy='strict-origin-when-cross-origin';frame.allow='autoplay; clipboard-write; encrypted-media; fullscreen; picture-in-picture';frame.allowFullscreen=true;body.appendChild(frame);}else if(p.actionType==='map'){const frame=document.createElement('iframe');let target=p.actionContent;if(!/^https?:\\/\\//i.test(target)){target='https://www.google.com/maps?q='+encodeURIComponent(target)+'&output=embed';}else if(target.includes('google.com/maps')&&!target.includes('/maps/embed')){try{const parsedMap=new URL(target);let place=parsedMap.searchParams.get('q')||parsedMap.searchParams.get('query')||'';if(!place){const m=parsedMap.pathname.match(/\\/maps\\/place\\/([^/]+)/);if(m)place=decodeURIComponent(m[1].replace(/\\+/g,' '));}if(place)target='https://www.google.com/maps?q='+encodeURIComponent(place)+'&output=embed';}catch(e){}}frame.src=target;frame.title='Mappa';frame.style.width='min(82vw,680px)';frame.style.height='min(68vh,620px)';frame.style.minHeight='280px';frame.style.border='0';frame.setAttribute('allowfullscreen','');body.appendChild(frame);}else if(p.actionType==='pdf'){const viewer=document.createElement('div');viewer.id='pdfViewer';viewer.style.width='min(88vw,760px)';viewer.style.height='min(72vh,680px)';viewer.style.minHeight='320px';viewer.style.overflow='auto';viewer.style.background='#555';viewer.style.padding='8px';viewer.style.boxSizing='border-box';viewer.textContent='Caricamento PDF...';viewer.style.color='white';viewer.style.textAlign='center';viewer.style.padding='24px';body.appendChild(viewer);if(window.ImageInteractiveBridge){ImageInteractiveBridge.loadPdf(p.id,p.actionContent);}else{loadExportedPdf(p.actionContent,viewer);}}else if(p.actionType==='panorama'){if(/\\.html?(?:[?#]|$)/i.test(p.actionContent)||p.actionContent.toLowerCase().includes('/tour')){const frame=document.createElement('iframe');frame.src=p.actionContent;frame.title='Tour virtuale 360°';frame.style.width='min(88vw,760px)';frame.style.height='min(72vh,680px)';frame.style.minHeight='320px';frame.style.border='0';frame.setAttribute('allowfullscreen','');body.appendChild(frame);}else{const viewer=document.createElement('div');viewer.id='panoramaViewer';viewer.style.width='min(82vw,680px)';viewer.style.height='min(65vh,560px)';viewer.style.minHeight='260px';body.appendChild(viewer);const css=document.createElement('link');css.rel='stylesheet';css.href='https://cdn.jsdelivr.net/npm/pannellum@2.5.6/build/pannellum.css';document.head.appendChild(css);const script=document.createElement('script');script.src='https://cdn.jsdelivr.net/npm/pannellum@2.5.6/build/pannellum.js';script.onload=()=>{if(window.pannellum)pannellum.viewer('panoramaViewer',{type:'equirectangular',panorama:p.actionContent,autoLoad:true});};document.head.appendChild(script);}}else if(p.actionType==='model3d'){const sf=p.actionContent.match(/(?:models|3d-models).*?([a-f0-9]{32})/i);if(p.actionContent.toLowerCase().indexOf('sketchfab.com')>=0&&sf){const frame=document.createElement('iframe');frame.src='https://sketchfab.com/models/'+sf[1]+'/embed';frame.title='Modello 3D Sketchfab';frame.style.width='min(82vw,680px)';frame.style.height='min(65vh,560px)';frame.style.minHeight='260px';frame.style.border='0';frame.setAttribute('allow','autoplay; fullscreen; xr-spatial-tracking');frame.setAttribute('allowfullscreen','');body.appendChild(frame);}else{const model=document.createElement('model-viewer');model.setAttribute('src',p.actionContent);model.setAttribute('camera-controls','');model.setAttribute('auto-rotate','');model.setAttribute('ar','');model.style.width='min(82vw,680px)';model.style.height='min(65vh,560px)';model.style.minHeight='260px';body.appendChild(model);if(!customElements.get('model-viewer')){const script=document.createElement('script');script.type='module';script.src='https://unpkg.com/@google/model-viewer/dist/model-viewer.min.js';document.head.appendChild(script);}if(/\\.3mf(?:[?#]|$)/i.test(p.actionContent)){body.innerHTML='<p>Il formato 3MF non è supportato direttamente da questo visualizzatore. Converti il modello in GLB/GLTF per visualizzarlo.</p>';}}}else if(p.actionType==='text'||p.actionType==='bubble'){const para=document.createElement('p');para.textContent=p.actionContent;if(p.actionType==='bubble')card.className='bubble';body.appendChild(para);}shade.style.display='block';const pin=Array.from(document.querySelectorAll('.pin')).find(el=>el.dataset.pinId===p.id);const stage=document.getElementById('stage'),sr=stage.getBoundingClientRect(),pr=pin?pin.getBoundingClientRect():sr;const w=card.offsetWidth,h=card.offsetHeight;let left=pr.left-sr.left+pr.width/2+12;let top=pr.top-sr.top-h-12;if(top<8)top=pr.bottom-sr.top+12;if(left+w>sr.width-8)left=pr.left-sr.left-w-12;if(left<8)left=8;if(left+w>sr.width-8)left=Math.max(8,sr.width-w-8);if(top+h>sr.height-8)top=Math.max(8,sr.height-h-8);card.style.left=left+'px';card.style.top=top+'px';if(card.className==='bubble'&&pin){const px=pr.left-sr.left+pr.width/2-left,py=pr.top-sr.top+pr.height/2-top;let tx,ty,rot;if(py>h){tx=Math.max(14,Math.min(w-30,px-11));ty=h-11;rot=45;}else if(py<0){tx=Math.max(14,Math.min(w-30,px-11));ty=-11;rot=225;}else if(px>w){tx=w-11;ty=Math.max(14,Math.min(h-30,py-11));rot=135;}else{tx=-11;ty=Math.max(14,Math.min(h-30,py-11));rot=315;}card.style.setProperty('--tail-x',tx+'px');card.style.setProperty('--tail-y',ty+'px');card.style.setProperty('--tail-rot',rot+'deg');}}let pdfJsPromise=null;function ensurePdfJs(){if(window.pdfjsLib)return Promise.resolve(window.pdfjsLib);if(pdfJsPromise)return pdfJsPromise;pdfJsPromise=new Promise((resolve,reject)=>{const s=document.createElement('script');s.src='https://cdn.jsdelivr.net/npm/pdfjs-dist@3.11.174/legacy/build/pdf.min.js';s.onload=()=>{if(!window.pdfjsLib){reject(new Error('Libreria PDF.js non disponibile'));return;}pdfjsLib.GlobalWorkerOptions.workerSrc='https://cdn.jsdelivr.net/npm/pdfjs-dist@3.11.174/legacy/build/pdf.worker.min.js';resolve(pdfjsLib);};s.onerror=()=>reject(new Error('Impossibile caricare PDF.js dal CDN. Verifica la connessione Internet.'));document.head.appendChild(s);});return pdfJsPromise;}function showPdfError(message){const v=document.getElementById('pdfViewer');if(v){v.textContent=String(message);v.style.color='white';v.style.padding='18px';}}function receivePdf(pinId,b64){const v=document.getElementById('pdfViewer');if(!v)return;ensurePdfJs().then(lib=>{const raw=atob(b64),bytes=new Uint8Array(raw.length);for(let i=0;i<raw.length;i++)bytes[i]=raw.charCodeAt(i);return lib.getDocument({data:bytes,isEvalSupported:false}).promise;}).then(pdf=>{v.innerHTML='';let chain=Promise.resolve();for(let n=1;n<=pdf.numPages;n++){chain=chain.then(()=>pdf.getPage(n)).then(page=>{const viewport=page.getViewport({scale:Math.min(1.6,(v.clientWidth-16)/page.getViewport({scale:1}).width)});const canvas=document.createElement('canvas'),ctx=canvas.getContext('2d');canvas.width=Math.floor(viewport.width);canvas.height=Math.floor(viewport.height);canvas.style.display='block';canvas.style.margin='0 auto 10px';canvas.style.maxWidth='100%';canvas.style.height='auto';v.appendChild(canvas);return page.render({canvasContext:ctx,viewport:viewport}).promise;});}return chain;}).catch(err=>showPdfError('Errore PDF: '+(err&&err.message?err.message:String(err))));}function updateEditorFields(){const t=document.getElementById('editorType').value,f=document.getElementById('editorFields');f.innerHTML='';if(t==='text'||t==='bubble'){f.innerHTML='<label for=editorTitle>Titolo (facoltativo)</label><input id=editorTitle type=text><label for=editorContent>Testo</label><textarea id=editorContent></textarea>';return;}const items=actionLists[t]||[];if(!items.length){const counts=Object.keys(actionLists).map(k=>k+': '+((actionLists[k]||[]).length)).join(', ');f.innerHTML='<p>Nessun contenuto disponibile per '+t+'. Liste ricevute dalla pagina: '+(counts||'nessuna')+'.</p>';return;}f.innerHTML='<label for=editorChoice>Seleziona contenuto</label><select id=editorChoice '+(t==='gallery'?'multiple size=6':'')+'></select>'+(t==='gallery'?'<p>Seleziona una o più foto (CTRL o pressione prolungata, secondo il dispositivo).</p>':'');const sel=document.getElementById('editorChoice');items.forEach((it,i)=>{const o=document.createElement('option');o.value=String(i);o.textContent=it.name;sel.appendChild(o);});}function openActionEditor(edit){const p=pinData.find(x=>x.id===selectedPinId);if(!p)return;editingPinId=p.id;document.getElementById('editorHeading').textContent=edit?'Modifica azione del pin':'Associa azione al pin';document.getElementById('editorType').value=edit?(p.actionType||'text'):'text';updateEditorFields();if(edit){const title=document.getElementById('editorTitle'),content=document.getElementById('editorContent'),choice=document.getElementById('editorChoice');if(title)title.value=p.actionTitle||'';if(content)content.value=p.actionContent||'';if(choice){const items=actionLists[p.actionType]||[];if(p.actionType==='gallery'){let selected=[];try{selected=JSON.parse(p.actionContent);}catch(e){}Array.from(choice.options).forEach((o,i)=>{o.selected=selected.indexOf(items[i]&&items[i].url)>=0;});}else{const idx=items.findIndex(it=>it.url===p.actionContent);if(idx>=0)choice.value=String(idx);}}}document.getElementById('editorShade').style.display='flex';}function closeEditor(){document.getElementById('editorShade').style.display='none';}function saveEditor(){const t=document.getElementById('editorType').value,title=document.getElementById('editorTitle'),content=document.getElementById('editorContent'),choice=document.getElementById('editorChoice');let value=content?content.value.trim():'';let label=title?title.value:'';if(choice){const items=actionLists[t]||[];if(t==='gallery'){const chosen=Array.from(choice.selectedOptions).map(o=>items[Number(o.value)]).filter(Boolean);if(!chosen.length){alert('Seleziona almeno una foto.');return;}value=JSON.stringify(chosen.map(it=>it.url));label='Galleria ('+chosen.length+' foto)';}else{const item=items[Number(choice.value)];if(!item){alert('Seleziona un contenuto disponibile.');return;}value=item.url;label=item.name;}}if(!value){alert('Inserisci il contenuto dell azione.');return;}if(window.ImageInteractiveBridge)ImageInteractiveBridge.onSaveAction(editingPinId,t,label,value);closeEditor();}function imageGeometry(){const img=document.getElementById('photo');const stage=document.getElementById('stage');if(!img||!img.naturalWidth||!stage)return null;const ir=img.getBoundingClientRect(),sr=stage.getBoundingClientRect();const w=ir.width,h=ir.height,iw=img.naturalWidth,ih=img.naturalHeight;let rw=w,rh=h;if(fit!=='fill'){const s=fit==='cover'?Math.max(w/iw,h/ih):Math.min(w/iw,h/ih);rw=iw*s;rh=ih*s;}return {left:ir.left-sr.left,top:ir.top-sr.top,rw:rw,rh:rh,ox:(w-rw)/2,oy:(h-rh)/2,stage:sr};}function coords(cx,cy){const g=imageGeometry();if(!g)return null;const px=cx-g.stage.left-g.left-g.ox,py=cy-g.stage.top-g.top-g.oy;if(px<0||py<0||px>g.rw||py>g.rh)return null;return {x:Math.max(0,Math.min(100,px/g.rw*100)),y:Math.max(0,Math.min(100,py/g.rh*100))};}function layout(){const layer=document.getElementById('pins');const g=imageGeometry();if(!g)return;layer.innerHTML='';");

    h.append("function pinSymbol(p){const icons={map:'📍',pdf:'PDF',image:'▧',link:'↗',youtube:'▶',spotify:'♫',panorama:'360',model3d:'3D',gallery:'▧',imageText:'▤',audio:'♫',excel:'▦',sheet:'▦',text:'T',bubble:'…'};return p.actionType? (icons[p.actionType]||'•'):'';}pinData.forEach(p=>{if(!p.visible)return;const b=document.createElement('button');b.className='pin'+(p.actionType?' has-action':'');b.addEventListener('click',e=>{e.stopPropagation();if(b.dataset.dragged==='1'){b.dataset.dragged='0';return;}showAction(p)});b.title=p.actionType?(p.actionTitle||p.actionType):p.id;b.dataset.pinId=p.id;b.style.width=p.size+'px';b.style.height=p.size+'px';b.style.background=p.color;const symbol=pinSymbol(p);if(symbol){const label=document.createElement('span');label.className='pin-symbol'+(/^[A-Za-z0-9]+$/.test(symbol)?' word':'');label.textContent=symbol;b.appendChild(label);}function place(x,y){const g=imageGeometry();if(g){b.style.left=(g.left+g.ox+g.rw*x/100)+'px';b.style.top=(g.top+g.oy+g.rh*y/100)+'px';}}place(p.x,p.y);let lastPosition={x:p.x,y:p.y},startPoint=null,didMove=false;b.addEventListener('pointerdown',e=>{e.preventDefault();e.stopPropagation();selectedPinId=p.id;dragging=b;lastPosition={x:p.x,y:p.y};startPoint={x:e.clientX,y:e.clientY};didMove=false;b.dataset.dragged='0';b.setPointerCapture(e.pointerId);if(window.ImageInteractiveBridge)ImageInteractiveBridge.onPinClick(p.id,p.x,p.y)});b.addEventListener('pointermove',e=>{if(dragging!==b)return;if(!didMove&&startPoint){const dx=e.clientX-startPoint.x,dy=e.clientY-startPoint.y;if(Math.sqrt(dx*dx+dy*dy)>5){didMove=true;b.dataset.dragged='1';}}if(!didMove)return;const q=coords(e.clientX,e.clientY);if(q){lastPosition=q;place(q.x,q.y);}});function finishDrag(e){if(dragging!==b)return;if(didMove){const q=coords(e.clientX,e.clientY);if(q)lastPosition=q;}dragging=null;if(didMove&&window.ImageInteractiveBridge)ImageInteractiveBridge.onPinMoved(p.id,lastPosition.x,lastPosition.y);startPoint=null;}b.addEventListener('pointerup',finishDrag);b.addEventListener('pointercancel',finishDrag);layer.appendChild(b);});}");
    h.append("document.getElementById('stage').addEventListener('click',function(e){if(e.target.closest('#editorShade')||e.target.closest('#actionShade'))return;const q=coords(e.clientX,e.clientY);if(!q)return;if(window.ImageInteractiveBridge)ImageInteractiveBridge.onPhotoTap(q.x,q.y);});");
    h.append("const img=document.getElementById('photo');if(img){img.onload=()=>{layout();if(window.ImageInteractiveBridge)ImageInteractiveBridge.onImageLoaded()};img.onerror=()=>{if(window.ImageInteractiveBridge)ImageInteractiveBridge.onImageError('Impossibile caricare l’immagine.');};}");
    h.append("window.addEventListener('resize',layout);setTimeout(layout,100);</script></body></html>");
    return h.toString();
  }

  private String downloadPdfForExport(String pdfUrl) throws Exception {
    final String requestedUrl = pdfUrl;
    java.util.concurrent.FutureTask<String> task = new java.util.concurrent.FutureTask<String>(
      new java.util.concurrent.Callable<String>() {
        public String call() throws Exception { return downloadPdfForExportNow(requestedUrl); }
      });
    Thread worker = new Thread(task, "PhotoPins-PDF-Export");
    worker.start();
    try {
      return task.get();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new Exception("Download PDF interrotto.");
    } catch (java.util.concurrent.ExecutionException e) {
      Throwable cause=e.getCause();
      throw new Exception(cause==null?"Errore durante il download PDF.":cause.getMessage());
    }
  }

  private String downloadPdfForExportNow(String pdfUrl) throws Exception {
    if (pdfUrl == null || pdfUrl.trim().length() == 0) throw new Exception("URL PDF vuoto.");
    URL url = new URL(pdfUrl.trim());
    if (!"https".equalsIgnoreCase(url.getProtocol()) && !"http".equalsIgnoreCase(url.getProtocol())) {
      throw new Exception("L'URL del PDF deve iniziare con http:// o https://.");
    }
    HttpURLConnection connection = null;
    InputStream input = null;
    try {
      connection = (HttpURLConnection) url.openConnection();
      connection.setInstanceFollowRedirects(true);
      connection.setConnectTimeout(15000);
      connection.setReadTimeout(30000);
      connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) PhotoPins");
      connection.setRequestProperty("Accept", "application/pdf,*/*");
      int status = connection.getResponseCode();
      if (status < 200 || status >= 300) throw new Exception("Il server ha risposto HTTP " + status + ".");
      int declared = connection.getContentLength();
      if (declared > 20 * 1024 * 1024) throw new Exception("PDF troppo grande: limite 20 MB per file.");
      input = connection.getInputStream();
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      byte[] buffer = new byte[8192];
      int count, total = 0;
      while ((count = input.read(buffer)) != -1) {
        total += count;
        if (total > 20 * 1024 * 1024) throw new Exception("PDF troppo grande: limite 20 MB per file.");
        output.write(buffer, 0, count);
      }
      if (total == 0) throw new Exception("Il file PDF è vuoto.");
      return "data:application/pdf;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP);
    } finally {
      if (input != null) try { input.close(); } catch(Exception ignored) {}
      if (connection != null) connection.disconnect();
    }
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
          if (total == 0) throw new Exception("Il file PDF è vuoto.");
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
      form.runOnUiThread(new Runnable(){public void run(){selectedPinId=id; QuandoPinSelezionato(id,x,y);}});
    }
    @JavascriptInterface public void onPhotoTap(final double x, final double y) {
      form.runOnUiThread(new Runnable(){public void run(){QuandoImmagineToccata(x,y); if(insertionMode) creaPinDaTocco(x,y);}});
    }
    @JavascriptInterface public void onPinMoved(final String id, final double x, final double y) {
      form.runOnUiThread(new Runnable(){public void run(){aggiornaPosizionePin(id,x,y);}});
    }
    @JavascriptInterface public void onSaveAction(final String pinId,final String type,final String title,final String content) {
      form.runOnUiThread(new Runnable(){public void run(){salvaAzioneDalPopup(pinId,type,title,content);}});
    }
    @JavascriptInterface public void onImageLoaded() {
      form.runOnUiThread(new Runnable(){public void run(){QuandoImmagineCaricata();}});
    }
    @JavascriptInterface public void onImageError(final String message) {
      form.runOnUiThread(new Runnable(){public void run(){QuandoErrore("IMMAGINE_NON_CARICATA",message);}});
    }
  }

  @SimpleEvent(description="Si verifica quando un pin viene selezionato.")
  public void QuandoPinSelezionato(String id,double x,double y) { EventDispatcher.dispatchEvent(this,"QuandoPinSelezionato",id,x,y); }
  @SimpleEvent(description="Si verifica quando il pin trascinato viene rilasciato.")
  public void QuandoPinSpostato(String id,double x,double y) { EventDispatcher.dispatchEvent(this,"QuandoPinSpostato",id,x,y); }
  @SimpleEvent(description="Si verifica quando l'utente tocca la fotografia fuori da un pin.")
  public void QuandoImmagineToccata(double x, double y) { EventDispatcher.dispatchEvent(this,"QuandoImmagineToccata",x,y); }
  @SimpleEvent(description="Si verifica quando la fotografia è stata caricata nel WebViewer.")
  public void QuandoImmagineCaricata() { EventDispatcher.dispatchEvent(this,"QuandoImmagineCaricata"); }
  @SimpleEvent(description="Si verifica dopo il caricamento corretto di un progetto JSON.")
  public void QuandoProgettoCaricato() { EventDispatcher.dispatchEvent(this,"QuandoProgettoCaricato"); }
  @SimpleEvent(description="Segnala un errore con codice e descrizione.")
  public void QuandoErrore(String codice,String messaggio) { EventDispatcher.dispatchEvent(this,"QuandoErrore",codice,messaggio); }
}
