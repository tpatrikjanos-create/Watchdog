# System

Saját Galaxy S24 (Android 16, root nélkül) távoli nézése és kezelése a munkahelyi gép böngészőjéből.

## Hol tart a projekt

| Fázis | Tartalom | Állapot |
|---|---|---|
| 1 | Megvalósíthatósági jelentés | Kész |
| 2 | App váz: beállítások, modulok, Shizuku, napló, GitHub build | Megvalósítva, tesztre vár |
| 3 | Távoli kapcsolat: szerver, párosítás, böngészős nézet, háttérben futás | Megvalósítva, tesztre vár |
| 4 | Fájlok, eszközállapot, értesítések, képernyő | Megvalósítva, tesztre vár |
| 5 | Tesztlista (lent) | Rajtad a sor |

Semmi nincs a te telefonodon tesztelve. A „tesztre vár” azt jelenti, hogy a kód lefordul és megírtam, de működni csak a te tesztlistád után mondhatjuk.

## 1. Aláíró kulcs beállítása (egyszer)

Enélkül a build nem indul el. A kulcs miatt települ minden frissítés a régi app fölé, a beállítások elvesztése nélkül.

1. GitHub → ez a repó → **Settings → Secrets and variables → Actions → New repository secret**.
2. Hozd létre a négy titkot a `System-GitHub-titkok.txt` fájlból: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
3. A `system-release.jks` fájlt és a txt-t mentsd el biztos helyre (ne ebbe a repóba, mert nyilvános). Ha a kulcs elveszik, a következő verzió csak az app törlése után települ.

## 2. APK letöltése

1. **Actions** fül → **Build APK** → a legutóbbi zöld futás.
2. Lent az **Artifacts** résznél töltsd le a `System-…` csomagot. Ez egy zip, benne az APK.
3. Új futást így indíthatsz: **Run workflow** gomb. Ezen kívül minden push után magától is lefut.

## 3. Telepítés a telefonra

1. Csomagold ki a zipet, és nyisd meg az APK-t. Ha kéri, engedélyezd az „Ismeretlen appok telepítését”.
2. Az appban a **Modulok** fülön kapcsold be, amit szeretnél. Ha valami hiányzik, a gomb a megfelelő beállításhoz visz.
3. **Értesítések:** az Android a nem Playből telepített appoknál letiltja ezt az engedélyt. Nyisd meg az app adatlapját (**App adatlap** gomb), és a jobb felső **⋮** menüben válaszd a „Korlátozott beállítások engedélyezése” pontot. Utána már be tudod kapcsolni.

## 4. Shizuku (thedjchi fork, watchdoggal)

1. Ha fent van az eredeti Shizuku, töröld le, és a Vezeték nélküli hibakeresés menüben szüntesd meg a párosítását.
2. Telepítsd a forkot: https://github.com/thedjchi/Shizuku/releases
3. Fejlesztői beállítások → Vezeték nélküli hibakeresés. Shizuku → Párosítás, a kódot a Shizuku értesítésébe írd be.
4. Állítsd a Shizukut korlátlan akkuhasználatra: Beállítások → Alkalmazások → Shizuku → Akkumulátor → Korlátlan.
5. **Egyszer egy gépről**, adb-vel (a gépre kell a Google platform-tools):
   ```
   adb shell pm grant moe.shizuku.privileged.api android.permission.WRITE_SECURE_SETTINGS
   ```
   Ez kell ahhoz, hogy a fork újraindítás után magától visszakapcsolja a vezeték nélküli hibakeresést.
6. A Shizuku beállításaiban kapcsold be az indításkori automatikus indítást és a watchdogot.
7. A System appban: **Shizuku** fül → **Engedély kérése** → **Teszt indítása**. Ha sikerül, ilyesmit ír ki: `uid=2000(shell)`.

## 5. Samsung beállítások (különben leállítja a háttérben)

- System és Shizuku: Akkumulátor → **Korlátlan**.
- Beállítások → Akkumulátor → Háttérhasználat korlátai: egyik se legyen az alvó appok között.
- Beállítások → Eszközkarbantartás → Automatikus optimalizálás → **Újraindítás szükség esetén: KI**.
- Fontos: újraindítás után, amíg a PIN-t be nem írod, az Android semmilyen appot nem indít el. Ezt nem lehet megkerülni.

## 6. Tailscale és a böngésző (egyszer)

1. Telepítsd a Tailscale-t a telefonra és a munkahelyi gépre, ugyanazzal a fiókkal jelentkezz be mindkettőn.
2. A telefonon a Tailscale-nél is: Akkumulátor → Korlátlan, és kapcsold be az „Always-on VPN”-t (Beállítások → Kapcsolatok → További beállítások → VPN → Tailscale ⚙ → Mindig bekapcsolt VPN).
3. System → Modulok → **Távoli kapcsolat** be. A **Kapcsolat** fülön látod a címet, pl. `http://100.x.y.z:8080`.
4. A munkahelyi Chrome-ban: `chrome://flags/#unsafely-treat-insecure-origin-as-secure` → írd be a címet → Enabled → Relaunch. Ez az élő képhez kell. Nélküle is megy minden, csak a képernyő gyorskép módban.
5. Nyisd meg a címet, és írd be a telefonon látható párosító kódot.

A szerver csak Tailscale-címekről enged be (100.64.0.0/10). A sima otthoni Wi-Fi-ről vagy az internetről nem érhető el. A forgalmat a Tailscale titkosítja (WireGuard).

## 5. fázis: tesztlista (te futtatod)

Pipáld végig, és ami nem megy, annak a Napló fülét másold ki és küldd el.

1. ☐ Az APK települ, az ikon egy sárga „!”.
2. ☐ Modulok: minden kapcsoló ki-be állítható, és az app bezárása, majd újranyitása után is megmarad.
3. ☐ Shizuku: Engedély kérése → Teszt indítása → `uid=2000(shell)`.
4. ☐ Távoli kapcsolat be: értesítés jelenik meg („System: távoli kapcsolat fut”), a Kapcsolat fülön látszik a `100.…` cím.
5. ☐ A munkahelyi gépről megnyílik a cím, és a párosító kóddal be lehet lépni. A rossz kódot elutasítja, 5 rossz után 5 percre zárol.
6. ☐ Áttekintés: akku, hálózat, tárhely és memória adatai helyesek.
7. ☐ Fájlok: DCIM/Screenshots megnyílik, látszanak az előnézetek, egy kép letölthető.
8. ☐ Feltöltés a Download mappába, átnevezés, új mappa, másolás és áthelyezés (⋯ menü → célmappa → Beillesztés ide).
9. ☐ Törlés: alapból tiltva. Bekapcsolás után működik, és előtte rákérdez.
10. ☐ Az Android/data megnyitását elutasítja, és megmondja, miért.
11. ☐ Értesítések: küldj magadnak egy Messenger-üzenetet, és nézd meg, megjelenik-e 10 mp-en belül. Előnézet ki: csak az app neve látszik.
12. ☐ Képernyő: az élő kép elindul (a Chrome-flag után), és a minőség állítása után újraindul.
13. ☐ Képernyő gyorskép mód flag nélkül is megy. A felébresztés gomb működik.
14. ☐ Wi-Fi ki a telefonon (csak mobilnet): pár mp után újra elérhető a gépről.
15. ☐ A telefon újraindítása, PIN beírása: 1–2 percen belül magától elindul a szerver és a Shizuku (fork), a gépről elérhető.
16. ☐ Shizuku leállítása a Shizuku appban: a System „Nem elérhető” állapotot mutat a Képernyő modulnál, a leállás bekerül a Shizuku fülre. Újraindítás után a visszaállást is rögzíti.
17. ☐ Az értesítés-hozzáférés visszavonása a beállításokban: a modul „Nem elérhető” állapotra vált, és a gomb visszavisz a beállításhoz.
18. ☐ Biztonság fül: egy másik böngészőből belépve az első gépről kiléptethető, utána a második gép újra kódot kér.
19. ☐ Hozzáférés egy teljesen más hálózatról (pl. a telefonod netmegosztásáról a laptoppal).

## Hibaelhárítás

- **A build piros, „Hiányzik a KEYSTORE_BASE64”:** az 1. lépés kimaradt.
- **A build piros, más hibával:** nyisd meg a futást, másold ki a piros lépés végét, és küldd el.
- **A Shizuku nem fut:** nézd meg a **Napló** fület. A **Másolás** gombbal az egész naplót elküldheted.
- **A képernyő „Leállt: …” hibát ír:** a hibaüzenet végén ott a scrcpy naplója. Másold ki a Napló fülről és küldd el.
- **Nincs élő kép, csak a „Gyorskép mód” gomb él:** a Chrome-flag nincs beállítva, vagy a cég letiltotta.
- **A gépről nem éred el:** mindkét eszközön fut a Tailscale? A Kapcsolat fülön látszik `100.` kezdetű cím?
- **Az app nem települ a régi fölé:** az új APK más kulccsal készült. Töröld a régit, vagy állítsd vissza az eredeti titkokat.

## Felépítés

```
app/src/main/java/com/system/remote/
├─ SystemApp.kt                    indulás
├─ core/
│  ├─ Model.kt                     modulok, állapotok, javítási műveletek
│  ├─ SettingsStore.kt             mentett kapcsolók (DataStore)
│  ├─ ModuleManager.kt             kapcsoló + valós feltételek = állapot
│  ├─ ShizukuController.kt         Shizuku figyelése, engedély, teszt
│  ├─ SystemNotificationListener.kt
│  ├─ DeviceInfo.kt
│  └─ AppLog.kt                    napló (fájlba is)
├─ server/
│  ├─ RemoteServer.kt              HTTP + WebSocket API (NanoHTTPD), csak Tailscale IP
│  ├─ RemoteService.kt             előtérben futó szolgáltatás, értesítéssel
│  ├─ BootReceiver.kt              indulás újraindítás / frissítés után
│  ├─ Auth.kt                      párosító kód, munkamenetek, előzmények
│  ├─ FileApi.kt, FilePerms.kt     fájlkezelő és a műveletenkénti kapcsolók
│  ├─ NotificationStore.kt         értesítések szűrése, megőrzése
│  ├─ DeviceStatus.kt              eszközadatok, applista, használat
│  └─ ScreenStreamer.kt            scrcpy-server indítása Shizukuval, H.264 továbbítás
├─ relay/ScreenRelay.kt            shell-ként fut: a scrcpy socket → pipe (SELinux miatt kell)
└─ ui/                             Compose felület (Áttekintés, Modulok, Kapcsolat, Shizuku, Napló)
app/src/main/assets/viewer.html    a böngészős nézet (egy fájl, a telefon szolgálja ki)
scrcpy.version                     melyik scrcpy-server kerül az APK-ba (a build tölti le)
```

### Képernyő: miért így
- A scrcpy-server shell jogosultsággal fut (Shizuku), ezért nem kell hozzá a MediaProjection jóváhagyás, ami Android 14 óta minden indításnál érintést kérne.
- Az SELinux nem engedi, hogy egy app közvetlenül a shell socketjéhez csatlakozzon. Ezért egy kis továbbító (ScreenRelay) is shellként fut, és a képet pipe-on adja át.
- A böngésző a WebCodecs-szel dekódol. Ez csak biztonságos környezetben működik, innen jön a Chrome-flag. Tartalék: a `screencap` gyorskép.
- MediaProjection tartalék nincs beépítve, mert az pont az „otthon hagyom” célt nem teljesítené.
