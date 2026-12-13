# Image-Interactive – estensione per MIT App Inventor

Estensione Java non visibile che visualizza una fotografia interattiva dentro un componente **WebViewer standard** già presente nella schermata. L'estensione genera la pagina HTML/SVG/JavaScript internamente: nei blocchi App Inventor non serve caricare HTML né usare URL temporanei.

## Utilizzo rapido

1. Inserire `WebViewer1` nella schermata.
2. In `Screen.Initialize`, chiamare `ImageInteractive1.ImpostaWebViewer(WebViewer1)`.
3. Chiamare `ImpostaImmagine(percorso)` con un URL, URI o percorso accessibile alla WebView.
4. Creare i pin con `AggiungiPin(id, x, y)`, coordinate percentuali 0-100.
5. Quando un pin viene toccato, viene generato `QuandoPinCliccato(id)`.\n6. Quando si tocca una zona libera della fotografia, viene generato `QuandoImmagineToccata(x,y,id)`: usa direttamente le coordinate e l'ID suggerito in `AggiungiPin(id,x,y)`.

## Blocchi

- `ImpostaWebViewer(WebViewer)`
- `ImpostaImmagine(source)`, `CancellaImmagine()`
- `AdattaImmagine("Contieni" | "Riempi" | "Allunga")`
- `ImpostaStilePinPredefinito(colore, dimensione)`
- `AggiungiPin(id,x,y)`, `AggiungiPinAutomatico(x,y)` (restituisce l'ID), `ModificaPin(id,colore,dimensione)`, `SpostaPin(id,x,y)`
- `EliminaPin(id)` (restituisce true/false), `CancellaPin()`, `MostraPin(id,visibile)`
- `NumeroPin()`, `OttieniDatiPin(id)`
- `EsportaProgetto()`, `CaricaProgetto(json)`
- Eventi: `QuandoPinCliccato(id)`, `QuandoImmagineToccata(x,y,id)`, `QuandoImmagineCaricata()`, `QuandoProgettoCaricato()`, `QuandoErrore(codice,messaggio)`

## Coordinate e adattamento

X e Y sono percentuali rispetto all'area effettivamente visibile della fotografia, non rispetto alle eventuali bande vuote del WebViewer. La posizione dei pin viene ricalcolata al ridimensionamento e quando cambia la modalità di adattamento.

## Percorsi immagine

Sono supportati URL HTTP/HTTPS, URI `content://`, URL `file://`, percorsi assoluti e percorsi relativi agli asset dell'app (`file:///android_asset/`). L'accessibilità dei file locali dipende dai permessi e dal percorso fornito da Android/App Inventor.

## Build

Il workflow GitHub Actions compila l'estensione usando il template ufficiale MIT e pubblica l'artefatto `Image-Interactive-AIX`.
