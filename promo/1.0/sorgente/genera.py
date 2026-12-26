# Rigenera le immagini di promo/1.0 da promo.html, con Chrome senza finestra (quattro alla volta).
# Senza argomenti le rifà tutte; con dei nomi solo quelle: python genera.py vocali widget
# Con --en fa le versioni inglesi, in promo/1.0/en: python genera.py --en
import pathlib, subprocess, sys, tempfile
from concurrent.futures import ThreadPoolExecutor

qui = pathlib.Path(__file__).resolve().parent
chrome = r"C:\Program Files\Google\Chrome\Application\chrome.exe"
inglese = "--en" in sys.argv
cartella = qui.parent / "en" if inglese else qui.parent
cartella.mkdir(exist_ok=True)
nomi = [a for a in sys.argv[1:] if a != "--en"] or ["copertina", "salvati", "media", "vocali", "gruppi", "gestiti", "volta", "guida", "widget", "glyph"]


def genera(scelta):
    nome, tema = scelta
    misura = "1600,900" if nome == "copertina" else "1080,1350"
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as profilo:
        subprocess.run([chrome, "--headless=new", f"--user-data-dir={profilo}", "--hide-scrollbars", "--allow-file-access-from-files",
                        f"--window-size={misura}", "--virtual-time-budget=3000", f"--screenshot={cartella / f'{nome}-{tema}.png'}",
                        f"{(qui / 'promo.html').as_uri()}?p={nome}&t={tema}{'&l=en' if inglese else ''}"], check=True, capture_output=True, timeout=60)
    return f"{nome}-{tema}.png"


with ThreadPoolExecutor(4) as gruppo:
    for fatto in gruppo.map(genera, [(n, t) for n in nomi for t in ("scuro", "chiaro")]):
        print(fatto)
