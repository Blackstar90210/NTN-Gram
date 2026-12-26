# Immagini della versione 1.0

Copertina 1600x900 e nove schede 1080x1350 (glyph, vocali, salvati, gestiti, gruppi, volta, media, widget, guida), in tema chiaro e scuro. Le versioni inglesi, con gli stessi nomi, sono in `en/`. Il README le usa tutte.

Le schermate sono ricostruite dal codice della 1.0, non sono screenshot del telefono; nomi, messaggi e foto sono inventati.

`sorgente/promo.html` le disegna con i caratteri di `designsystem/`; aprendolo con `?p=vocali&t=scuro` si vede una sola immagine. `python sorgente/genera.py` rifà i PNG con Chrome; con `--en` rifà quelli inglesi (nella pagina: `&l=en`). Le traduzioni sono nella tabella `EN` di `promo.html`.

Il retro del telefono, stilizzato con la disposizione del Phone (3), è disegnato in `promo/phone3.js`.
