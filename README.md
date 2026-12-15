# Image-Interactive – estensione per MIT App Inventor

Estensione Java non visibile che visualizza una fotografia interattiva dentro un componente **WebViewer standard** già presente nella schermata. L'estensione genera internamente HTML, CSS e JavaScript: nei blocchi App Inventor non serve caricare HTML né usare URL temporanei.

## Utilizzo rapido

1. Inserire `WebViewer1` nella schermata.
2. In `Screen.Initialize`, chiamare `ImageInteractive1.ImpostaWebViewer(WebViewer1)`.
3. Chiamare `ImpostaImmagine(percorso)` con un URL, URI o percorso accessibile alla WebView.
4. Per aggiungere pin, attivare `ModalitaInserimentoPin(true)` e toccare la fotografia.
5. Terminato l'inserimento, chiamare `ModalitaInserimentoPin(false)`.

## Metodi

- `ImpostaWebViewer(WebViewer)`
- `ImpostaImmagine(source)`, `CancellaImmagine()`
- `AdattaImmagine("Contieni" | "Riempi" | "Allunga")`
- `ModalitaInserimentoPin(attiva)`: attiva/disattiva la creazione visuale dei pin. È disattivata all'avvio.
- `ImpostaStilePinPredefinito(colore, dimensione)`: definisce l'aspetto dei nuovi pin.
- `ModificaPinSelezionato(colore, dimensione)`
- `EliminaPinSelezionato()`
- `CancellaPin()`
- `EsportaProgetto()`: **Metodo**, restituisce una stringa JSON.
- `ImportaProgetto(json)`: **Metodo**, importa immagine, adattamento e pin da una stringa JSON esportata.
- `CaricaProgetto(json)`: alias mantenuto per compatibilità con i vecchi progetti.
- `AggiungiLink(url)`, `AggiungiImmagine(url)`, `AggiungiYouTube(url)`, `AggiungiSpotify(url)`: aggiungono un URL alla rispettiva categoria. Ripetere il blocco per aggiungere più contenuti; ogni chiamata aggiunge una voce senza cancellare le precedenti.
- `CancellaListaLinks()`, `CancellaListaImages()`, `CancellaListaYouTube()`, `CancellaListaSpotify()`: svuotano la rispettiva categoria.
- `AggiungiMappa(indirizzoOUrl)`, `AggiungiPDF(url)`, `AggiungiPanoramica(url)`, `AggiungiModello3D(url)`: aggiungono rispettivamente una località/URL, un PDF, una foto panoramica 360° o un modello 3D. Per Mappa, PDF e Panoramica è anche possibile inserire direttamente il dato nell'editor dell'azione del pin, senza predisporre una lista.
- `CancellaListaMappe()`, `CancellaListaPDF()`, `CancellaListaPanoramiche()`, `CancellaListaModelli3D()`: svuotano le rispettive categorie.
- Le azioni si associano e modificano con `AssociaAzioneAlPinSelezionato()` e `ModificaAzionePinSelezionato()`. Per YouTube usare URL video standard o youtu.be; per le mappe è preferibile un URL Google Maps Embed. Il PDF deve essere raggiungibile pubblicamente via HTTP/HTTPS; viene tentata la visualizzazione tramite Google Docs Viewer, quindi il servizio deve poter recuperare il file. Le panoramiche possono essere immagini equirettangolari 360° (rapporto 2:1) oppure URL di tour virtuali HTML (aperti in iframe). I modelli GLB/GLTF sono visualizzati nel visualizzatore 3D; i link Sketchfab vengono riconosciuti e aperti nel visualizzatore Sketchfab incorporato. Il formato 3MF richiede conversione in GLB/GLTF nella versione attuale. Link di prova: panorama equirettangolare `https://pannellum.org/images/alma.jpg`; PDF pubblico `https://www.w3.org/WAI/ER/tests/xhtml/testfiles/resources/pdf/dummy.pdf`; modello GLB `https://modelviewer.dev/shared-assets/models/Astronaut.glb`; modello Sketchfab `https://sketchfab.com/models/748a42b0931c42618bba833b962572c/embed`.

## Proprietà

- `NumeroPin`: **Proprietà** di sola lettura, restituisce il numero di pin presenti.

## Eventi

- `QuandoImmagineToccata(x,y)`: tocco su una zona libera della fotografia. Non crea un pin se la modalità inserimento è disattivata.
- `QuandoPinSelezionato(id,x,y)`: un pin è stato selezionato toccandolo.
- `QuandoPinSpostato(id,x,y)`: posizione finale dopo il trascinamento di un pin.
- `QuandoImmagineCaricata()`
- `QuandoProgettoCaricato()`
- `QuandoErrore(codice,messaggio)`

## Comportamento

- La modalità di inserimento è disattivata all'avvio: i tocchi accidentali sulla fotografia non creano pin.
- Quando la modalità è attiva, un tocco sulla fotografia crea un pin con ID automatico e lo seleziona.
- Toccando un pin lo si seleziona; trascinandolo con il dito lo si sposta.
- Modifica ed eliminazione agiscono sempre sul pin selezionato. Gli ID sono gestiti internamente e comunicati solo tramite gli eventi.
- Le coordinate X e Y sono percentuali (0-100) riferite all'area effettiva della fotografia.

## Percorsi immagine

Sono supportati URL HTTP/HTTPS, URI `content://`, URL `file://`, percorsi assoluti e percorsi relativi agli asset dell'app (`file:///android_asset/`). L'accessibilità dei file locali dipende dai permessi e dal percorso fornito da Android/App Inventor.

## Build

Il workflow GitHub Actions compila l'estensione usando il template ufficiale MIT e pubblica l'artefatto `Image-Interactive-AIX`.
