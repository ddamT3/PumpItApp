<p align="center">
  <img src="../app/src/main/res/drawable-nodpi/pumpitapp_wordmark.png" alt="PumpItApp" width="320">
</p>

# Guida utente — PumpItApp

Versione 26.12.002 | [English](user_guide_en.md) | [Progetto](../README.md)

## 1. A cosa serve

PumpItApp è un'applicazione Android gratuita e indipendente per consultare i dati del microinfusore e del monitoraggio continuo della glicemia (CGM) acquisiti da Tandem Source. È pensata per esplorare i dati, osservare gli eventi registrati e consultare le informazioni disponibili su pompa, sensore e set infusionale, con particolare attenzione agli utenti europei di Tandem t:slim X2.

Non è un'app ufficiale Tandem, non controlla l'erogazione di insulina e non modifica la terapia. Non utilizzarla per decisioni terapeutiche, allarmi in tempo reale o emergenze. I dati possono essere incompleti o non aggiornati. La compatibilità con tutti i dispositivi e account non è garantita. Per architettura, sorgenti e ricompilazione consulta il [README](../README.md).

## 2. Installazione e primo accesso

1. Apri [GitHub Releases](https://github.com/ddamT3/PumpItApp/releases) e scarica l'APK ufficiale della versione desiderata. È richiesto Android 10 o successivo.
2. Apri il file APK e segui le richieste di Android. Se necessario, autorizza temporaneamente l'installazione dalla sorgente utilizzata.
3. Avvia PumpItApp e accedi con le credenziali del tuo account Tandem Source.
4. Per aggiornare, mantieni l'app installata: non disinstallarla per aggirare un errore di firma, perché potresti perdere i dati locali.

## 3. Login

| Controllo | Funzione |
| --- | --- |
| Email / Password | Credenziali del proprio account Tandem Source. |
| Icona occhio | Mostra o nasconde la password. |
| Remember me | Conserva le credenziali per gli accessi successivi, mediante archiviazione protetta. Disattiva se non desideri conservarle. |
| Load data automatically at startup | Avvia il caricamento dei dati all'apertura secondo le preferenze di accesso; richiede una sessione autorizzata. |
| Sign in | Avvia l'autenticazione; Loading... indica operazione in corso. |
| Exit | Chiude l'app senza cancellare intenzionalmente cache e preferenze. |
| User Guide | Apre nel browser questa guida, scegliendo Italiano oppure English. |
| Report Issue | Mostra un avviso privacy e apre i moduli pubblici GitHub. |
| Advanced debug | Apre la pagina Monitor per diagnostica ed export della cache. |

La barra inferiore permette di passare tra Dashboard, Calendar, Pump, Sensor Set e Login. Il puntino di Login è verde dopo autenticazione riuscita, rosso dopo un fallimento; quello di Dashboard è verde con Data Updated; quello di Sensor Set è rosso in presenza degli avvisi descritti sotto. Non sono allarmi medici. Il tasto Indietro di Android richiede l'uscita dall'app, salvo operazioni in corso e normale gestione di tastiera e dialoghi.

## 4. Dashboard

La linea rossa centrale del grafico identifica l'istante a cui si riferisce la tabella superiore.

| Campo | Significato |
| --- | --- |
| Day / Hour | Giorno e ora del cursore. |
| Event | Evento del dispositivo associato all'istante. |
| CHO | Carboidrati registrati. |
| CGM | Glicemia disponibile al cursore. |
| IOB | Insulina attiva riportata/elaborata dai dati disponibili. |
| Basal | Velocità basale riportata dai dati disponibili. |
| Bolus | Bolo registrato in prossimità del cursore. |

- Frecce sinistra/destra accanto a ogni campo: spostano il cursore temporale al riferimento precedente/successivo per il campo scelto.
- Pulsanti 3h, 6h, 12h, 24h, 36h: cambiano l'ampiezza temporale visibile.
- Trascinamento orizzontale: sposta la timeline mantenendo fermo il cursore centrale; la finestra e la tabella si aggiornano al rilascio. Le aree scoperte durante il gesto possono essere vuote.
- Icona Refresh: richiede un aggiornamento dei dati correnti.
- Indicatore TIME, quando presente: tocca per leggere il dettaglio dell'evento temporale; Close chiude il dialogo.

Il grafico comprende le sezioni IOB, CGM, BASAL ed EVENT, oltre ai marcatori di boli e carboidrati e alle modalità utente disponibili (Normal, Sleep, Exercise, Eating Soon). Un valore assente non equivale a zero. Last data indica l'ultimo timestamp del dataset Dashboard, non l'ora di aggiornamento del server.

| Stato | Significato |
| --- | --- |
| Data Updated (verde) | Acquisizione corrente validata e pubblicata. |
| Data Cached (rosso) | Dati locali salvati, potenzialmente non aggiornati. |
| Historical (arancione) | Dataset storico temporaneo. |

## 5. Calendar

- Previous month / Next month: le frecce ai lati del mese cambiano il mese visualizzato.
- Start: riporta il calendario al mese della data selezionata.
- Tocca un giorno per applicare subito la selezione. Non serve un pulsante di conferma; le date future non sono utilizzabili per acquisire dati futuri.
- Selected date mostra la data scelta. I puntini indicano le date disponibili nel dataset corrente, con colore coerente con lo stato dati.
- Download events JSON: richiede l'esportazione degli eventi pompa relativi alla finestra selezionata.

La finestra di acquisizione è di sette giorni; le richieste storiche non sostituiscono il dump corrente salvato.

## 6. Pump

La pagina mostra le impostazioni disponibili della pompa in sola consultazione.

| Controllo | Funzione |
| --- | --- |
| General | Impostazioni generali, Control-IQ, avvisi e promemoria disponibili. |
| Schede con nome profilo | Consultazione dei singoli profili; il puntino identifica quello attivo. |
| Frecce su/giù delle sezioni | Espandono o comprimono le sezioni predisposte. |
| Download settings JSON | Esporta le impostazioni della pompa. |
| Retry | Ripete il caricamento in caso di errore, quando disponibile. |

Data source indica la provenienza e la data disponibile. La selezione delle schede non cambia il profilo attivo sulla pompa.

## 7. Sensor Set

Mostra i dati disponibili sul sensore, sul set infusionale, sull'insulina residua e sulla batteria. La fine stimata del sensore non è una scadenza misurata direttamente dal sensore.

- Sync with Android calendar: abilita la sincronizzazione opzionale dei promemoria sensore e set infusionale; concedi i permessi richiesti e usa un calendario scrivibile. Gli eventi sono creati o aggiornati dopo il successivo aggiornamento corrente riuscito.
- Disattivando la sincronizzazione vengono rimossi gli eventi gestiti da PumpItApp. Le notifiche sono affidate al calendario Android.
- Export Sensor Set JSON: salva le informazioni visualizzate nella pagina.
- Date del giorno/scadute e insulina residua minore o uguale a 20 U: evidenziate in rosso e grassetto. Il puntino rosso di Sensor Set indica almeno uno di questi avvisi.

I promemoria non sono allarmi di sicurezza.

## 8. Aggiornamento dell'app

Nella pagina Login:

| Controllo | Funzione |
| --- | --- |
| REV | Versione installata. |
| Auto update | Abilita il controllo automatico delle nuove release, al massimo una volta al giorno; non installa automaticamente. |
| Check update | Controllo manuale, disponibile quando Auto update è disattivato e non ci sono operazioni in corso. |
| Download / Install | Apre la finestra della release disponibile; Install indica che il file è pronto. |
| Download APK | Scarica l'APK della release mostrata. |
| Cancel download | Interrompe il download. |
| Install APK | Richiede l'installazione tramite Android. |
| Close | Chiude la finestra quando consentito. |

Leggi le note di rilascio. L'installazione richiede sempre il consenso dell'utente; un errore di firma non va aggirato disinstallando l'app.

## 9. Advanced debug / Monitor

Questa pagina è destinata principalmente alla diagnosi di problemi tecnici.

| Controllo | Funzione |
| --- | --- |
| Export current cache | Esporta la generazione corrente in ZIP dopo autenticazione e verifica dell'appartenenza all'account. |
| Enable memory profiler | Abilita il campionamento diagnostico della memoria; a profiler spento i campioni mostrati sono storici. |
| Export CSV | Esporta le statistiche e il tracking diagnostico disponibili. |
| Export crash report | Esporta il rapporto di crash disponibile. |
| Reset statistics | Chiede conferma prima di cancellare le statistiche diagnostiche e lo storico CSV, non la cache sanitaria. |
| Reset / Cancel | Conferma o annulla il reset diagnostico. |
| Exit | Torna a Login; non equivale al tasto Indietro Android. |

La pagina mostra anche memoria del dispositivo, heap applicativo, picchi campionati, eventi recenti e fasi completate. I picchi sono osservazioni campionate, non misure assolute.

## 10. Export, privacy e assistenza

Gli export sono salvati in Download/PumpItApp. I nomi mascherati non anonimizzano il contenuto: ZIP e JSON possono contenere dati sanitari e identificativi. Non pubblicarli. Non condividere credenziali, cache, screenshot personali o log non verificati.

Per un problema di accesso controlla rete e credenziali; per dati mancanti controlla lo stato e riprova il refresh; per promemoria mancanti controlla permessi, calendario e successivo aggiornamento riuscito. In Login usa Report Issue, leggi l'avviso, poi Open GitHub per aprire i moduli Bug Report o Feature Request. Serve un account GitHub; le segnalazioni sono pubbliche. Indica solo versione app, versione Android, modello telefono e descrizione riproducibile, senza dati personali. Nessun dato viene inviato automaticamente dall'app.

Vedi anche [limiti noti](known_limitations.md).
