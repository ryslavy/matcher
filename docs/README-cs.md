<p align="center">
  <img src="gallery/v1.3.6/00-matcher-banner.jpg" alt="Matcher — Liquid Glass Android TV Launcher" width="700" />
</p>

# Matcher — Uživatelský návod pro Android TV / Google TV (CZ)

Tato příručka shrnuje ovládání, nové funkce, úpravy vzhledu i bezpečný návrat do původního stavu pro launcher **Matcher** (postavený na [CleanYourTV](https://github.com/Gathin23/cleanyourtv) s 3D optickým Liquid Glass, 7 styly skla a 9 lokalizovanými modulárními doplňky).

> 📸 **[Kompletní fotogalerie release `v1.3.5` (9 nových snímků živého 4K Aerial *Liquid Clear*, 2řádkových pilulek, `3×2` Ovládacího centra, Objevovat & Rádia + `v1.2.5` + `v1.2.2` + `v1.1.2` + 43 snímků `v1.1.1`) → `GALLERY.md`](GALLERY.md)**

| Nově v `v1.3.5` — Živý 4K Aerial Home, 2řádkové pilulky & vinyl | Nově v `v1.3.5` — Ovládací centrum `3×2` nad 4K Aerialem |
|---|---|
| ![v1.3.5 Home](gallery/v1.3.5/01-home-aerial-2row-pills.jpg) | ![v1.3.5 Ovládací centrum](gallery/v1.3.5/05-control-center-3x2-header.jpg) |

| Nově v `v1.3.5` — Objevovat & Pokračovat (bez reklam) | Nově v `v1.3.5` — 6sloupcová 16:9 Knihovna aplikací & řazení |
|---|---|
| ![v1.3.5 Objevovat](gallery/v1.3.5/07-discover-watch-next.jpg) | ![v1.3.5 Knihovna aplikací](gallery/v1.3.5/09-app-library-6col-sort.jpg) |

---

## 1. Ovládání dálkovým ovladačem (tříúrovňové mapování)

Výchozí mapa pro **Xiaomi TV Box S 3rd Gen** (upravíš v [`my-theme/config.json`](../my-theme/config.json) pod `app_keys`; kromě krátkého stisku a podržení `hold:` lze k libovolnému tlačítku přidat i dvojklik `double:` — tlačítka bez `double:` reagují okamžitě bez zpoždění):

| Tlačítko na ovladači | Krátký stisk (Tap) | Podržení ~0,5 s (`hold:`) |
|---|---|---|
| **Domů** (`HOME`) | Domovská obrazovka Matcher | **Ovládací centrum** (funguje i přes spuštěné aplikace!) |
| **Zpět** (`BACK`) | Zpět (na ploše otevře Spořič) | **Nedávné aplikace** (přepínač aplikací přes cokoliv) |
| **Aplikace** (`ALL_APPS`) | **Knihovna aplikací** (přes cokoliv) | **Ambient spořič / Aerial video** |
| **Netflix** | **Nuvio** | **Netflix** |
| **YouTube** | **TizenTube Cobalt** | **Spotify** |
| **Prime Video** | **Oneplay** | **Rychlá lišta Jasu / nočního filtru** |
| **Xiaomi TV+** | **Magenta TV** | **Rychlá lišta Časovače spánku** |
| **Mikrofon** | **Google Assistant** (nativně) | — |

> **Hraní her (Moonlight apod.):** Funkce `gamepad_passthrough` automaticky propouští vstupy z připojeného herního ovladače přímo do hry bez zásahu launcheru.

---

## 2. Hlavní funkce na TV

### Vzhled, 7 stylů skla, Typografie, 6sloupcové mřížky a 60 FPS engine (`v1.2.0` – `v1.3.6`)
- **Novinky `v1.3.6`:** Sjednocený **Liquid Glass 2.0** materiál bez viditelného přechodu mezi okrajem a vnitřkem napříč všemi 6 styly skla, zapnutým i vypnutým *Rozostřením pozadí na Domů*, Dockem, horními pilulkami, Media Mini-Playerem, velkými i vnořenými menu a všemi 9 doplňky (`GlassKit`) — včetně ostré prizmatické refrakce na okrajích Docku, pilulek, přehrávače i hodin pro všechny styly, odstranění tří odstínů černé na Obsidián docku a plné podpory *Barevné záře za dockem* i v Media Mini-Playeru a kontextovém menu Nastavení; plynulý **slider Krytí skla (`0–100 %`, po 5 %)** pro celý launcher i všech 9 doplňků; nový přepínač **Pohyb tapety** (jemné Ken Burns přibližování/posouvání pro statické tapety s živou GPU refrakcí, sliderem Hz za otevřenými menu a přesným pozastavením/obnovením ze stejného snímku jak pro pohyb fotek, tak pro Aerial/Lokální videa za okny, doplňky a při pohybu v Media Mini-Playeru); nová ikona a TV banner **Liquid Glass Ribbon „M“**; přepracované **Nastavení launcheru s levým svislým postranním panelem**; vylepšené dialogy **Místní a USB fotky/videa** (bez ořezu okrajů, tlačítko Smazat vpravo s potvrzením, sjednocené názvy ve 36 jazycích, tlačítko Zavřít); plus 7 oprav z upstreamu CleanYourTV a kompletní audit stability, bezpečnosti a výkonu (`486/486` testů).
- **Novinky `v1.3.4` – `v1.3.5`:** 5fázová responzivní 2řádková horní lišta bez zkráceného data či 1písmenných pilulek, responzivní `autoSize` titulky nad Dockem, univerzální přeskočení tapety/videa i 1-klik *Uložit aktuální fotku z webu* (Picsum → Místní fotky) v podmenu Nastavení Ovládacího centra, tichý dávkový lokální ADB force-stop v Nedávných, lokální & USB video/foto tapety s QR web správcem, univerzální výběr systémového spořiče, obousměrné řazení v Knihovně (`A–Z ↔ Z–A`, datum instalace), mřížka v Nedávných, 2řádková hlavička Ovládacího centra a nastavitelná ikona VPN.
- **Novinky `v1.3.3`:** Jednotná **6sloupcová mřížka 16:9 bannerů** v přepracované **Knihovně aplikací** (včetně elegantní tmavé gradient karty pro aplikace bez TV banneru) a **adaptivní 1–6sloupcové Složky** (při 1–5 aplikacích se karty automaticky zvětší a okno zkompaktní, při 6+ aplikacích se srovnají na 6 sloupců stejně jako Knihovna); sjednocené pořadí horních ikon **`Vstupy → Wi-Fi → Objevovat → Nedávné → Knihovna`** na Domů i v Ovládacím centru včetně živého zeleného/oranžového/červeného stavu Wi-Fi v Ovládacím centru a 3-režimové volby **Mini-přehrávač médií** (*Hrající i pozastavené / Jen při přehrávání / Skryto*, 36 jazyků); oprava ztráty rozmazání pozadí při nastavení `Tapeta = Žádná`; a oprava učení tlačítek TCL dálkových ovladačů sdílejících `KEY_UNKNOWN` (`scanCode 240`, PR #7 od `@artlp`).
- **Novinky `v1.3.2`:** Individuální nastavení umístění horních ikon (**Domů / Ovládací centrum / Obojí / Skryto**) i tvaru každé z 6 pilulek na Domů (**Kulatá** vs **Široká s textem**) s automatickou ochranou proti přetečení horní lišty; automatická synchronizace města z doplňku **Počasí** (`WeatherLocationProvider`) + vyhledávání města přímo na TV přes Open-Meteo; a oprava rozmazání pozadí po návratu z náhledu Světového času.
- **Novinky `v1.3.0` – `v1.3.1`:** Přibalený variabilní font **Inter** (`opsz` + `wght`), živý TV výběr písma rozhraní s náhledem (*Nastavení → Vzhled → Písmo rozhraní*) a **35 MB** streamovaný upload vlastních `.ttf`/`.otf` fontů přes mobilní QR (BYOF) s automatickou podporou `opsz` osy (např. `SF-Pro.ttf`).
- **Novinky `v1.2.8` – `v1.2.9`:** Sync na CleanYourTV `v3.7.0`, rozšíření na **36 jazyků** (`ja`, `el`, `sl`, `315/315` sad doplňků), živá záře Netflix/YouTube (`32×32` `vividColor`), horizontálně posuvný přetékající Dock až pro **16 aplikací**, plně interaktivní automatický systémový spořič (`ClockDream`), kompletní podpora myši / air-mouse, **6 stylů GPU 60 FPS animací oken** a Android 14 samoléčení `HomeKeyService` po aktualizaci.
- **Novinky `v1.2.7`:** Nový 9. oficiální doplněk **Rádio** (`com.ryslavy.matcher.radio` — čistý BYOS internetový přehrávač bez přednahraných stanic, QR webový editor z mobilu s importem/exportem CSV/M3U/PLS/ASX, volitelné vyhledávání Radio Browser, přehrávání na pozadí s živými ICY názvy skladeb a `MediaSession`, 33 jazyků); **60 FPS GPU zrychlení `GlassKit`** napříč všemi 9 doplňky (`GLOW_CACHE` bez živých `BlurMaskFilter`ů + GPU `RenderNode` FBO cache pro AGSL panel + oprava D-pad fokusu na backdropu); **skutečná prostorová barevná záře i na horních pilulkách** (1:1 s dockem přes `BitmapShader`); a oprava přejmenování/skrytí aplikací v QR web editoru (propisování i do Knihovny aplikací a karet modulů + tlačítka *+ Add to Rename / + Add to Hidden* + okamžitý reload).
- **Novinky `v1.2.6`:** Okamžitá živá aktualizace tapety do všech otevřených oken, Media Mini-Playeru, složek, Nastavení i otevřených doplňků bez nutnosti zavřít a znovu otevřít; rozšířené slidery *Kvality živé refrakce* až po **`Nativní (1920×1080)`** a **`60 Hz`** s rychlým nativním Skia vzorkováním (nulové full-res Java `int[]` kopie) a přímým propojením i se spořičem (vč. automatického fallbacku na fotku z Home / Picsum / Immich, když video neběží); plus oprava ověřování podpisu APK v updateru pro Android TV 9 (Xiaomi Mi Box S) a jednotné **v1+v2+v3** podepisování všech 9 APK.
- **Novinky `v1.2.5`:** Živé 4K/1080p **Aerial video jako tapeta na Home** s živou refrakcí v reálném čase, **4 slidery Kvality živé refrakce** (rozlišení `240×135`–`Nativní` + nezávislé Hz až do `60 Hz`), globální přepínač **Ostré hrany (`0 dp`)** napříč celým launcherem i všemi 8 doplňky (vč. wobbly rámečku), přepínač **Mléčné vyplnění**, sjednocené **Krytí skla (30–100 %)** a odstraněný diagonální odlesk i u mini lišt Jasu a Časovače spánku, podpora **výchozího systémového spořiče Android TV (`DreamService`)** a automatická detekce pozemního tuneru **Anténa / TNT** ve Vstupech.
- **7 předvoleb materiálu skla (`GlassStyle`):** Přímo v *Nastavení launcheru → Styl skla* lze živě přepínat mezi **Tónované sklo**, **Čistě černé (OLED)**, **Světlé mléčné** (plná inverze do světlého skla s tmavým grafitovým textem, ikonami a tmavým Fresnel focus ringem), **Křišťálově čiré**, **Čisté tekuté sklo** *(novinka `v1.2.2` — průzračné křišťálové sklo po celé ploše Docku i pilulek s jemným odleskem, lehčím rozostřením a malinko širšími Liquid Glass hranami všude)*, **Barevné (Material You)** a **Auto (Den / Noc)** — synchronizovaně pro Home, Dock, horní pilulky, všechny modály i všech 8 doplňků (`GlassKit`).
- **4vrstvý optický Liquid Glass 2.0 & 60 FPS Dock:** Dock běží ve 100% hardwarové GPU cache (`LAYER_TYPE_HARDWARE` VRAM, **0,00 % jank** na 2 GB RAM boxu) s oddělenou barevnou vrstvou `DockTintOverlayView` pro sametové `420 ms` barevné přechody pod složkami i aplikacemi, živým laděním **Krytí pruhu docku (30–100 %)** napříč všemi 7 styly skla, 3-režimovou **Barevnou září za dockem** (*Plná / Jen záře / Vypnuto* ovládající i rozmazaný barevný nádech `heroArt` z aplikací/složek), zarovnanými **tečkami a počtem aplikací vpravo nad dockem**, filtrem **Doplňky v Nedávných** (*Skryté / Podle karet modulů / Všechny*), volbou **písma motivu** (`outfit` / `manrope` / `system`) a oficiálním názvem **Matcher** + adaptivní Liquid Glass ikonou a 16:9 TV bannerem. Každá vrstva opticky láme přesně to, co je pod ní (nad cizími streamovacími aplikacemi se automaticky přepíná čistý frosted režim bez úniku tapety).
- **Režim 100% ostrého Home, Rozostření vnořených menu a globální Optika tekutého skla:**
  - Přepínač **Rozostření pozadí na Home** vypne celoobrazovkový blur za okny (plocha venku zůstane 100% ostrá bez ztmavení) a nezávislý přepínač **Rozostření vnořených menu** umožní ponechat 100% ostré i rodičovské okno za kontextovými nabídkami.
  - Plovoucí okna, kontextová menu i doplňky si automaticky vykreslí vlastní mléčný rozostřený vnitřek cachovaný v GPU `RenderNode` (plynulých 60 FPS, bez nežádoucí průhlednosti) s ostrými `960×540` / `640×360` optickými okraji.
  - Přepínač **Optika tekutého skla** nyní platí jednotně pro celý launcher, všech 8 doplňků i plovoucí rychlé lišty *Jasu* a *Časovače spánku*.
- **Náhodné webové tapety (`picsum.photos`), 3stupňové plynulé přenačítání a 16 rozvržení mřížky:**
  - V *Nastavení launcheru → Tapeta* (nebo jedním klikem v QR web editoru z mobilu) vybereš **Náhodnou fotku z webu (Picsum)** (`1920×1080` CC0/Unsplash, automatická hodinová rotace + offline cache); přepnutí na *Bez tapety* okamžitě čistí starý lom na hranách Docku i pilulek.
  - Změny tapet a nastavení se aplikují okamžitě na místě bez černého probliknutí (Tier 1), změny mřížky se plynule prolnou se zachováním fokusu (Tier 2), všech **16 kombinací (`4–7 sloupců × 0–3 řádky pod dockem`)** sedí na 1080p bez ořezu a **Karty modulů** čistě skrývají ikony jak na Home, tak v Knihovně aplikací.
- **3D naklánění dlaždic, 4K HEVC Aerial spořič a sezónní tapety:** Dlaždice reagují 3D pružinovým náklonem a světelným odleskem (`TileSheenDrawable`), Apple TV 4K HEVC Aerial videa podporují připínání oblíbených scén (`★`), místní počasí a OLED ochranu, plus dynamické tapety (`wallpaper_moods`) a volitelné **3D skleněné hodiny (iOS 26)**.

### Učení tlačítek ovladače na TV, QR editor & OTA aktualizace (`v1.2.0` + `v1.2.1`)
- **Učení tlačítek přímo na TV (bez PC a ADB):** V *Nastavení launcheru → Tlačítka ovladače → Naučit tlačítko* stačí stisknout libovolnou zkratku na ovladači a přiřadit jí nezávisle **Krátký stisk**, **Dvojklik** i **Podržení (0,5 s)**.
- **Rozšířený QR web editor z mobilu:** Kromě klíčů pro TMDB / Trakt / Plex / Home Assistant / Immich umožňuje z telefonu spravovat tlačítka ovladače (s rozbalovacím seznamem nainstalovaných aplikací), vlastní názvy a skrytí aplikací, město/souřadnice počasí, nahrát tapetu přímo z galerie telefonu, zapnout Picsum a exportovat/importovat `config.json`.
- **OTA aktualizace přímo na TV a rychlé skripty z PC:** U podepsaných GitHub Release APK (`v1.2.0+`) lze aktualizovat launcher i všech 8 doplňků přímo v *Nastavení launcheru → Aktualizace (GitHub)* (včetně automatického znovupřipojení služeb Přístupnosti po aktualizaci na Androidu 14) nebo jedním příkazem přes `update.ps1` / `update.sh` bez instalace JDK/SDK (viz [`UPDATE.md`](../UPDATE.md)).

### Složky, Knihovna aplikací a Media Mini-Player
- **Složky:** Podrž **OK** na libovolné aplikaci → *Přidat do složky* → *Nová složka*. Uvnitř složky lze kdykoliv přidávat další aplikace (*+ Přidat*), přejmenovat ji, přesouvat dlaždice nebo ji rozpustit.
- **Přesun a skrytí dlaždic:** Podrž **OK** na libovolné dlaždici → *Přesunout* nebo *Odebrat z domovské obrazovky* (aplikace zůstane dostupná v Knihovně aplikací).
- **Media Mini-Player:** Při přehrávání hudby/videa se v horní liště objeví otáčející se vinylová deska — kliknutím otevřeš kompaktní přehrávač s přepínáním zdrojů a posuvníkem času.

### Objevovat (*Discover*), Chytrá domácnost & Nastavení přes QR z mobilu
- **Objevovat** *(ikona kompasu v horní části Ovládacího centra)*:
  - **Pokračovat ve sledování (*Watch Next*)** s možností povolení oprávnění `READ_TV_LISTINGS` jedním kliknutím přes lokální ADB.
  - **Nesponzorované tipy** (TMDB / Trakt / Plex) filtrované na tvé nainstalované aplikace, včetně přímého otevírání v Nuvio.
- **Nastavení z mobilu přes QR kód** *(Nastavení → Nastavit z mobilu (QR) nebo tlačítko QR v Objevovat)*:
  - Zobrazí QR kód na dočasný lokální web na TV — z telefonu pohodlně zadáš API klíče a adresy pro **TMDB, Trakt, Plex, Home Assistant i Immich**. Po zavření dialogu se server okamžitě vypne.
- **Chytrá domácnost a živé kamery PiP (Home Assistant):** Po zadání adresy, tokenu a entit přes QR se přímo v Ovládacím centru objeví přepínače světel, zásuvek, scén i **živý plovoucí náhled kamer (`camera.*`)** přes jakoukoliv aplikaci.
- **Fotky z Immich:** Periodická synchronizace vybraného alba z vlastního Immich serveru.

### Zvuky, Air-Mouse a Ochrana proti pádu
- **Jemné UI zvuky kliknutí** a **podpora myši / Air-Mouse** na všech obrazovkách i vyskakovacích oknech.
- **Crash Watchdog** hlídá opakované pády launcheru a umí bezpečně přepnout zpět na výchozí systémový launcher.
- **Výchozí launcher & bezpečný návrat přímo na TV:** v *Nastavení launcheru → Bezpečnost a obnova* lze jedním klikem nastavit **Matcher jako výchozí launcher (lokální ADB)** (včetně Wi-Fi pojistky pro `setupwraith` a automatického rollbacku), zapnout **Přesměrování tlačítka Domů (Přístupnost)** pro zamčené TV boxy bez ADB, nebo kdykoliv bezpečně **Obnovit původní launcher (ADB)**.

---

## 3. Modulární doplňky (9 výchozích + 40+ dalších v upstreamu)

Výchozí sada 9 doplňků má **100% přeložené rozhraní ve všech 36 jazycích** (včetně češtiny, slovenštiny, polštiny, maďarštiny, japonštiny, řečtiny, slovinštiny a angličtiny) a sdílí GPU-akcelerovaný [`GlassKit.java`](../patches/addons/brightness/app/src/main/java/io/github/maxhayim/brightness/GlassKit.java) (Liquid Glass 2.0 + 7 stylů skla vč. *Čistého tekutého skla* + Material 3 Expressive blur + `GLOW_CACHE` focus ring):

1. **Jas (`Brightness`)** — ztlumení pod minimum TV + teplý noční filtr + rychlá lišta.
2. **Časovač spánku (`Sleep Timer`)** — uspání za 15–120 min, týdenní rozvrh a výjimky, HDMI-CEC + rychlá lišta.
3. **Sluchátka (`Headphones`)** — stav baterie a automatická pauza + ztlumení TV při odpojení sluchátek.
4. **Bluetooth připojení (`Bluetooth Connect`)** — rychlé připojení/odpojení spárovaných BT zařízení.
5. **Noční zvuk (`Quiet Hours`)** — noční strop hlasitosti.
6. **Počasí (`Weather`)** — 3denní předpověď a kvalita ovzduší (Open-Meteo) + automatická synchronizace města s launcherem.
7. **Světový čas (`World Clock`)** — až 6 světových měst + volitelný spořič.
8. **Kapacita a paměť (`Capacity Stats`)** — živý přehled RAM a úložiště.
9. **Rádio (`Radio`)** — čistý BYOS internetový přehrávač rádií (QR editor CSV/M3U/PLS/ASX, Radio Browser, ICY metadata & `MediaSession`).

> **Libovolné přidávání a odebírání doplňků:** Doplňky jsou 100% volitelné. Můžeš instalaci add-onů přeskočit parametrem `-SkipAddons`, nepotřebné karty skrýt v *Nastavení → Karty modulů* či odinstalovat, nebo si vybrat **kterýkoliv ze 40+ doplňků v upstreamu** ([`Gathin23/cleanyourtv/tree/main/addons`](https://github.com/Gathin23/cleanyourtv/tree/main/addons) — např. `ad-blocking` pro Pi-hole/AdGuard Home, `tv-hub` pro IPTV/M3U, `frigate-glance`, `game-day`, `remote-access`, `scoreboard`, `files-card`, `floating-clock`, `winter-cabin`, `koi-pond`, `neon-dream` aj.). Nově přidané doplňky lze pomocí `GlassKit.java` snadno vizuálně sladit s Liquid Glass 2.0 vzhledem Matcheru (přesný postup pro lidi i AI agenty je v [`SKILL.md`](../SKILL.md#playbook-4--adding-visually-matching-glasskit-or-removing-modular-add-ons)).

---

## 4. Kde najít zbytek zdrojového kódu a jak začít na vlastní TV / boxu

Matcher funguje jako **overlay sada patchů** nad upstream projektem [**`Gathin23/cleanyourtv`**](https://github.com/Gathin23/cleanyourtv) (ověřeno na CleanYourTV 3.6+, commit [`b3ba652`](https://github.com/Gathin23/cleanyourtv/commit/b3ba652f81ef752d45ac93a950dd9256a09b3ada)). Proto jsou ve složce `patches/` jen naše nové a upravené soubory — samotný Gradle projekt, základ launcheru, zdrojáky add-onů, 34+ témat a profily pro 518+ TV jsou v upstreamu a [`apply-setup.py`](../apply-setup.py) / [`apply-setup.ps1`](../apply-setup.ps1) si ověřený commit stáhnou automaticky.

| Co hledáš | Kde to najdeš |
|---|---|
| **Základní projekt launcheru + Gradle** | [`Gathin23/cleanyourtv/tree/main/launcher`](https://github.com/Gathin23/cleanyourtv/tree/main/launcher) |
| **Zdrojové kódy všech 40+ add-onů** | [`Gathin23/cleanyourtv/tree/main/addons`](https://github.com/Gathin23/cleanyourtv/tree/main/addons) |
| **33+ hotových témat** | [`Gathin23/cleanyourtv/tree/main/themes`](https://github.com/Gathin23/cleanyourtv/tree/main/themes) |
| **Databáze 504+ modelů TV / boxů** | [`Gathin23/cleanyourtv/tree/main/docs/devices`](https://github.com/Gathin23/cleanyourtv/tree/main/docs/devices) a [`examples/`](https://github.com/Gathin23/cleanyourtv/tree/main/examples) |
| **Návod na mapování tlačítek ovladače** | [`Gathin23/cleanyourtv/blob/main/docs/REMOTE.md`](https://github.com/Gathin23/cleanyourtv/blob/main/docs/REMOTE.md) |
| **Bezpečnostní pravidla & přepínače** | [`DOS-AND-DONTS.md`](https://github.com/Gathin23/cleanyourtv/blob/main/docs/DOS-AND-DONTS.md) a [`switches.md`](https://github.com/Gathin23/cleanyourtv/blob/main/docs/switches.md) |

### Postup pro novou TV / box
Matcher je otestovaný primárně na **Xiaomi TV Box S 3rd Gen** (`MiTV-AFMU0`, Android 14). **Každý výrobce TV má vlastní specifika** (u integrovaných TV jako Sony, TCL, Philips nebo Hisense bývají na systémové balíčky navázané HDMI vstupy, obrazové režimy nebo tuner; některé Xiaomi/Oppo firmware navíc hlídají povolené `applicationId` pro HOME).

1. **Zapni ADB ladění na TV a naklonuj Matcher na PC:**
   - Na TV: **Nastavení → Systém → O zařízení → Číslo sestavení Android TV OS** (klikni **7× OK**) → **Možnosti pro vývojáře** → zapni **Ladění USB** (případně **Bezdrátové ladění** na Androidu 14).
   - Na PC:
     ```powershell
     git clone https://github.com/ryslavy/matcher.git
     cd matcher
     ```
2. **Zjisti přesný model své TV / boxu a verzi Androidu:**
   ```powershell
   adb shell getprop ro.product.manufacturer
   adb shell getprop ro.product.model
   adb shell getprop ro.build.version.sdk
   ```
3. **Zkontroluj profil svého modelu v upstream databázi CleanYourTV** (`docs/devices/` a `DOS-AND-DONTS.md`, po spuštění skriptu i lokálně v `./cleanyourtv/docs/devices/`).
4. **Nikdy nespouštěj `my-debloat.txt` na jiném než `MiTV-AFMU0` zařízení** — pro všechny ostatní TV/boxy použij parametr `-SkipDebloat` a před zásahem si ulož seznam zapnutých balíčků (`adb shell pm list packages -e > backup\enabled.txt`).
5. **Kompatibilita podle verze Androidu a GPU:**
   * **Android 13/14+ (`SDK 33+`):** plný 3D AGSL Liquid Glass 2.0 + hardwarový Material 3 Expressive blur.
   * **Android 8–12 (`SDK 26–32`):** automatický čistý fallback bez AGSL shaderu, vše ostatní funguje stejně.
   * **Slabší GPU / 1–1,5 GB RAM TV (např. MediaTek MT5895):** v `my-theme/config.json` zapni `"reduced_motion": true` a `"glow_snap": true` a v Nastavení vypni *Liquid Glass* optiku.

---

## 5. Vypínání vizuálních prvků a rychlé příkazy z PC

Většinu efektů lze snadno vypnout nebo upravit i bez znalosti kódu (nebo o to požádat svého AI agenta — repozitář obsahuje `AGENTS.md` a `SKILL.md`):
* **Přímo v TV (*Ovládací centrum → Nastavení → Nastavení launcheru*):** Styl skla (7 předvoleb vč. *Čistého tekutého skla*), **Písmo rozhraní** (*Outfit / Inter / Manrope / Systémové / Vlastní `.ttf` nebo `.otf`* s živým náhledem + nahrání z telefonu přes QR), Krytí pruhu docku (30–100 %), Barevná záře za dockem (*Plná / Jen záře / Vypnuto*), Doplňky v Nedávných, 3D Liquid Glass hodiny, **Optika tekutého skla** (globálně pro launcher i doplňky), **Rozostření pozadí na Home**, **Rozostření vnořených menu**, Náhodná webová tapeta (Picsum), Tlačítka ovladače (*Naučit tlačítko*), Zvuky kliknutí, OLED ochrana spořiče, Aerial videa, region Objevovat, Znovu načíst launcher a OTA Aktualizace (GitHub).
* **V [`my-theme/config.json`](../my-theme/config.json) (bez kompilace):** `dock_glass`, `dock_opacity`, `cinematic_home`, `ambient_glow`, `app_glow`, `reduced_motion`, `glow_snap`, `columns`, `dock_apps`, `app_labels`, `app_keys`, `font` (`"inter"`, `"manrope"`, `"system"` nebo `"custom"` místo výchozího písma Outfit pro celé rozhraní), vlastní tapety v `my-theme/wallpapers/`.
* **Vlastní výběr doplňků:** nepotřebné doplňky můžeš kdykoliv odebrat nebo naopak přidat kterýkoliv ze 40+ doplňků z `cleanyourtv/addons/` a nechat AI agenta sladit jeho vzhled přes `GlassKit.java` (postup v [`SKILL.md`](../SKILL.md#playbook-4--adding-visually-matching-glasskit-or-removing-modular-add-ons)).
* **Vlastní město pro počasí/slunce:** uprav `latitude`, `longitude`, `weather_city` v [`patches/launcher-config.xml`](../patches/launcher-config.xml) (výchozí `Prague`) před buildem.

> **Důležité před prvním nasazením s debloatem na Android 14:** Na TV v **Nastavení → Síť a internet** nejdříve svou Wi-Fi **Zapomeň** a znovu se k ní připoj, aby síť nevlastnil `setupwraith`.
>
> **Bezdrátové ladění (Android 14) a Linux / macOS / Windows:** Pro Bezdrátové ladění nejprve spáruj TV přes `adb pair <IP>:<PAIR_PORT>` a pak předej aktivní port jako `<IP>:<PORT>`. Všechny skripty mají **nativní multiplatformní Python 3 verzi** (`apply-setup.py`, `update.py`, `switch-theme.py`, `restore-all.py` — čistá standardní knihovna bez nutnosti `pip`) fungující stejně na **Linuxu, macOS i Windows**, vedle původních Windows PowerShell skriptů `.ps1`.

```bash
# Linux / macOS / Windows (Python 3 — doporučeno):
# Bezpečné nasazení na jakýkoliv Android TV / Google TV box (bez Xiaomi debloatu):
python3 apply-setup.py <TV_IP> --skip-debloat

# Kompletní nasazení včetně debloatu (jen Xiaomi TV Box S 3rd Gen / MiTV-AFMU0):
python3 apply-setup.py <TV_IP>

# Nahrání úprav v my-theme/config.json (vlastní appky, ovladač, vizuální přepínače):
python3 switch-theme.py my-theme <TV_IP>

# Vyzkoušení jiného z 30+ témat (zachová dock, názvy i tlačítka):
python3 switch-theme.py --list
python3 switch-theme.py aurora <TV_IP>

# Rychlá binární instalace/aktualizace z GitHub Releases (bez JDK/SDK):
python3 update.py <TV_IP>                     # aktualizace launcheru + nainstalovaných doplňků
python3 update.py <TV_IP> --install-addons    # nainstaluje i všech 8 doplňků + oprávnění

# Kompletní návrat do původního stavu:
python3 restore-all.py <TV_IP>
```

*(Na Windows můžeš případně použít i PowerShell ekvivalenty `.\apply-setup.ps1 -TvHost <TV_IP>`, `.\switch-theme.ps1`, `.\update.ps1` a `.\restore-all.ps1`.)*

Po dokončení úprav počkej **15 sekund** před restartem TV boxu a vypni síťové ADB ladění v *Možnostech pro vývojáře*, pokud ho už nepotřebuješ.
