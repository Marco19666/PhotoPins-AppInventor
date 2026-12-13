package com.photopins.appinventor;

import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.view.View;
import com.google.appinventor.components.annotations.DesignerComponent;
import com.google.appinventor.components.annotations.SimpleEvent;
import com.google.appinventor.components.annotations.SimpleFunction;
import com.google.appinventor.components.annotations.SimpleObject;
import com.google.appinventor.components.common.ComponentCategory;
import com.google.appinventor.components.runtime.AndroidNonvisibleComponent;
import com.google.appinventor.components.runtime.ComponentContainer;
import com.google.appinventor.components.runtime.EventDispatcher;
import com.google.appinventor.components.runtime.WebViewer;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@DesignerComponent(
  version = 1,
  description = "Crea immagini interattive con pin tramite un WebViewer standard di App Inventor.",
  category = ComponentCategory.EXTENSION,
  nonVisible = true
)
@SimpleObject(external = true)
public class ImageInteractive extends AndroidNonvisibleComponent {
  private WebView webView;
  private String imageSource = "";
  private String fitMode = "contain";
  private String defaultPinColor = "#E53935";
  private int defaultPinSize = 18;
  private long nextPinSequence = 1;
  private String selectedPinId = "";
  private final LinkedHashMap<String, PinData> pins = new LinkedHashMap<String, PinData>();

  private static class PinData {
    String id;
    double x;
    double y;
    String color;
    int size;
    boolean visible;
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

  @SimpleFunction(description="Imposta il colore esadecimale e la dimensione predefiniti dei nuovi pin.")
  public void ImpostaStilePinPredefinito(String colore, int dimensione) {
    if (!isColor(colore) || dimensione < 6 || dimensione > 100) {
      QuandoErrore("STILE_NON_VALIDO", "Colore esadecimale non valido o dimensione fuori dall'intervallo 6-100 dp.");
      return;
    }
    defaultPinColor = colore;
    defaultPinSize = dimensione;
  }

  @SimpleFunction(description="Aggiunge un pin identificato da id. X e Y sono percentuali (0-100) rispetto all'area effettiva della fotografia.")
  public void AggiungiPin(String id, double x, double y) {
    if (!validId(id) || !validPosition(x,y)) {
      QuandoErrore("PIN_NON_VALIDO", "ID obbligatorio e coordinate comprese tra 0 e 100.");
      return;
    }
    if (pins.containsKey(id)) {
      QuandoErrore("ID_DUPLICATO", "Esiste già un pin con questo ID.");
      return;
    }
    pins.put(id, new PinData(id,x,y,defaultPinColor,defaultPinSize,true));
    selectedPinId = id;
    render();
  }

  @SimpleFunction(description="Crea automaticamente un pin nella posizione indicata e restituisce il suo ID univoco.")
  public String AggiungiPinAutomatico(double x, double y) {
    if (!validPosition(x,y)) {
      QuandoErrore("COORDINATE_NON_VALIDE", "Le coordinate devono essere comprese tra 0 e 100.");
      return "";
    }
    String id = generaIdPin();
    pins.put(id, new PinData(id,x,y,defaultPinColor,defaultPinSize,true));
    selectedPinId = id;
    render();
    return id;
  }

  @SimpleFunction(description="Modifica colore e dimensione di un pin esistente.")
  public void ModificaPin(String id, String colore, int dimensione) {
    PinData p = pins.get(id);
    if (p == null) { QuandoErrore("PIN_INESISTENTE", "Nessun pin con questo ID."); return; }
    if (!isColor(colore) || dimensione < 6 || dimensione > 100) {
      QuandoErrore("STILE_NON_VALIDO", "Colore esadecimale non valido o dimensione fuori dall'intervallo 6-100 dp.");
      return;
    }
    p.color=colore; p.size=dimensione; render();
  }

  @SimpleFunction(description="Sposta un pin alle nuove coordinate percentuali.")
  public void SpostaPin(String id, double x, double y) {
    PinData p = pins.get(id);
    if (p == null) { QuandoErrore("PIN_INESISTENTE", "Nessun pin con questo ID."); return; }
    if (!validPosition(x,y)) { QuandoErrore("COORDINATE_NON_VALIDE", "Le coordinate devono essere comprese tra 0 e 100."); return; }
    p.x=x; p.y=y; render();
  }

  @SimpleFunction(description="Elimina il pin con l'ID indicato. Restituisce true se il pin è stato eliminato.")
  public boolean EliminaPin(String id) {
    if (id == null || id.trim().length() == 0) {
      QuandoErrore("ID_NON_VALIDO", "Indica l'ID del pin da eliminare.");
      return false;
    }
    PinData removed = pins.remove(id.trim());
    if (removed == null) {
      QuandoErrore("PIN_INESISTENTE", "Nessun pin con ID: " + id);
      return false;
    }
    if (id.trim().equals(selectedPinId)) selectedPinId = "";
    render();
    return true;
  }

  @SimpleFunction(description="Elimina il pin attualmente selezionato toccandolo nella fotografia.")
  public boolean EliminaPinSelezionato() {
    if (selectedPinId.length() == 0) {
      QuandoErrore("NESSUN_PIN_SELEZIONATO", "Tocca prima il pin da eliminare.");
      return false;
    }
    return EliminaPin(selectedPinId);
  }

  @SimpleFunction(description="Restituisce l'ID del pin attualmente selezionato.")
  public String IdPinSelezionato() { return selectedPinId; }

  @SimpleFunction(description="Elimina tutti i pin.")
  public void CancellaPin() { pins.clear(); selectedPinId = ""; render(); }

  @SimpleFunction(description="Mostra o nasconde un pin.")
  public void MostraPin(String id, boolean visibile) {
    PinData p=pins.get(id);
    if (p == null) { QuandoErrore("PIN_INESISTENTE", "Nessun pin con questo ID."); return; }
    p.visible=visibile; render();
  }

  @SimpleFunction(description="Restituisce il numero di pin.")
  public int NumeroPin() { return pins.size(); }

  @SimpleFunction(description="Restituisce i dati JSON di un pin.")
  public String OttieniDatiPin(String id) {
    PinData p=pins.get(id);
    if (p == null) return "";
    try {
      JSONObject o=new JSONObject(); o.put("id",p.id); o.put("x",p.x); o.put("y",p.y);
      o.put("colore",p.color); o.put("dimensione",p.size); o.put("visibile",p.visible);
      return o.toString();
    } catch(Exception e) { return ""; }
  }

  @SimpleFunction(description="Esporta immagine, modalità e pin in un JSON versionato.")
  public String EsportaProgetto() {
    try {
      JSONObject root=new JSONObject(); root.put("version",1); root.put("image",imageSource); root.put("fit",fitMode);
      JSONArray array=new JSONArray();
      for (PinData p:pins.values()) {
        JSONObject o=new JSONObject(); o.put("id",p.id); o.put("x",p.x); o.put("y",p.y);
        o.put("color",p.color); o.put("size",p.size); o.put("visible",p.visible); array.put(o);
      }
      root.put("pins",array); return root.toString();
    } catch(Exception e) { QuandoErrore("ESPORTAZIONE_FALLITA",e.getMessage()); return ""; }
  }

  @SimpleFunction(description="Carica un progetto precedentemente esportato con EsportaProgetto.")
  public void CaricaProgetto(String json) {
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
        loaded.put(id,new PinData(id,x,y,color,size,o.optBoolean("visible",true)));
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

  private void render() {
    if (webView==null) return;
    final String html=buildHtml();
    form.runOnUiThread(new Runnable() { public void run() {
      if (webView!=null) webView.loadDataWithBaseURL("file:///android_asset/",html,"text/html","UTF-8",null);
    }});
  }

  private String buildHtml() {
    String safeImage=escapeHtml(imageSource);
    StringBuilder data=new StringBuilder("[");
    boolean first=true;
    for(PinData p:pins.values()) {
      if(!first)data.append(","); first=false;
      data.append("{id:'").append(jsEscape(p.id)).append("',x:").append(p.x).append(",y:").append(p.y)
        .append(",color:'").append(p.color).append("',size:").append(p.size).append(",visible:").append(p.visible).append("}");
    }
    data.append("]");
    StringBuilder h=new StringBuilder();
    h.append("<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=1'>");
    h.append("<style>*{box-sizing:border-box}html,body{margin:0;width:100%;height:100%;background:#151922;font-family:Arial,sans-serif;overflow:hidden}");
    h.append("#stage{position:relative;width:100%;height:100%;overflow:hidden;display:flex;align-items:center;justify-content:center}");
    h.append("#photo{display:block;max-width:100%;max-height:100%;width:100%;height:100%;object-fit:").append(fitMode).append("}");
    h.append("#pins{position:absolute;inset:0;pointer-events:none}.pin{position:absolute;transform:translate(-50%,-50%);border-radius:50%;border:2px solid white;box-shadow:0 2px 8px #0009;pointer-events:auto;padding:0;cursor:pointer}");
    h.append("#empty{color:#fff;text-align:center;padding:24px}</style></head><body><div id='stage'>");
    if(imageSource.length()>0) h.append("<img id='photo' src='").append(safeImage).append("' alt='Immagine interattiva'>");
    else h.append("<div id='empty'>Seleziona un'immagine con il blocco ImpostaImmagine.</div>");
    h.append("<div id='pins'></div></div><script>");
    h.append("const pinData=").append(data).append(";const fit='").append(fitMode).append("';");
    h.append("function layout(){const img=document.getElementById('photo');const layer=document.getElementById('pins');if(!img||!img.naturalWidth)return;const w=img.clientWidth,h=img.clientHeight,iw=img.naturalWidth,ih=img.naturalHeight;let rw=w,rh=h;");
    h.append("if(fit!=='fill'){const s=fit==='cover'?Math.max(w/iw,h/ih):Math.min(w/iw,h/ih);rw=iw*s;rh=ih*s;}const ox=(w-rw)/2,oy=(h-rh)/2;layer.innerHTML='';");
    h.append("pinData.forEach(p=>{if(!p.visible)return;const b=document.createElement('button');b.className='pin';b.title=p.id;b.style.width=p.size+'px';b.style.height=p.size+'px';b.style.background=p.color;b.style.left=(ox+rw*p.x/100)+'px';b.style.top=(oy+rh*p.y/100)+'px';b.onclick=(e)=>{e.stopPropagation();if(window.ImageInteractiveBridge)ImageInteractiveBridge.onPinClick(p.id)};layer.appendChild(b);});}");
    h.append("document.getElementById('stage').addEventListener('click',function(e){const img=document.getElementById('photo');if(!img||!img.naturalWidth)return;const w=img.clientWidth,h=img.clientHeight,iw=img.naturalWidth,ih=img.naturalHeight;let rw=w,rh=h;if(fit!=='fill'){const s=fit==='cover'?Math.max(w/iw,h/ih):Math.min(w/iw,h/ih);rw=iw*s;rh=ih*s;}const ox=(w-rw)/2,oy=(h-rh)/2;const r=this.getBoundingClientRect();const px=e.clientX-r.left-ox,py=e.clientY-r.top-oy;if(px<0||py<0||px>rw||py>rh)return;const x=Math.max(0,Math.min(100,px/rw*100)),y=Math.max(0,Math.min(100,py/rh*100));if(window.ImageInteractiveBridge)ImageInteractiveBridge.onPhotoTap(x,y);});");
    h.append("const img=document.getElementById('photo');if(img){img.onload=()=>{layout();if(window.ImageInteractiveBridge)ImageInteractiveBridge.onImageLoaded()};img.onerror=()=>{if(window.ImageInteractiveBridge)ImageInteractiveBridge.onImageError('Impossibile caricare l’immagine.');};}");
    h.append("window.addEventListener('resize',layout);setTimeout(layout,100);</script></body></html>");
    return h.toString();
  }

  private String escapeHtml(String s) { return s.replace("&","&amp;").replace("\"","&quot;").replace("'","&#39;").replace("<","&lt;").replace(">","&gt;"); }
  private String jsEscape(String s) { return s.replace("\\","\\\\").replace("'","\\'").replace("\n"," ").replace("\r"," "); }

  private class PinBridge {
    @JavascriptInterface public void onPinClick(final String id) {
      form.runOnUiThread(new Runnable(){public void run(){selectedPinId=id; QuandoPinCliccato(id);}});
    }
    @JavascriptInterface public void onPhotoTap(final double x, final double y) {
      form.runOnUiThread(new Runnable(){public void run(){QuandoImmagineToccata(x,y,generaIdPin());}});
    }
    @JavascriptInterface public void onImageLoaded() {
      form.runOnUiThread(new Runnable(){public void run(){QuandoImmagineCaricata();}});
    }
    @JavascriptInterface public void onImageError(final String message) {
      form.runOnUiThread(new Runnable(){public void run(){QuandoErrore("IMMAGINE_NON_CARICATA",message);}});
    }
  }

  @SimpleEvent(description="Si verifica quando l'utente tocca un pin.")
  public void QuandoPinCliccato(String id) { EventDispatcher.dispatchEvent(this,"QuandoPinCliccato",id); }
  @SimpleEvent(description="Si verifica quando l'utente tocca la fotografia fuori da un pin. X e Y sono percentuali 0-100; id è un identificativo univoco suggerito per il nuovo pin.")
  public void QuandoImmagineToccata(double x, double y, String id) { EventDispatcher.dispatchEvent(this,"QuandoImmagineToccata",x,y,id); }
  @SimpleEvent(description="Si verifica quando la fotografia è stata caricata nel WebViewer.")
  public void QuandoImmagineCaricata() { EventDispatcher.dispatchEvent(this,"QuandoImmagineCaricata"); }
  @SimpleEvent(description="Si verifica dopo il caricamento corretto di un progetto JSON.")
  public void QuandoProgettoCaricato() { EventDispatcher.dispatchEvent(this,"QuandoProgettoCaricato"); }
  @SimpleEvent(description="Segnala un errore con codice e descrizione.")
  public void QuandoErrore(String codice,String messaggio) { EventDispatcher.dispatchEvent(this,"QuandoErrore",codice,messaggio); }
}
