# System

Saját Galaxy S24 (Android 16, root nélkül) távoli nézése és kezelése a munkahelyi gép böngészőjéből.

## Hol tart a projekt

| Fázis | Tartalom | Állapot |
|---|---|---|
| 1 | Megvalósíthatósági jelentés | Kész |
| 2 | App váz: beállítások, modulok, Shizuku, napló, GitHub build | **Megvalósítva, tesztre vár** |
| 3 | Távoli kapcsolat: szerver, bejelentkezés, böngészős nézet | Következik |
| 4 | Fájlok, eszközállapot, értesítések, képernyő | Később |
| 5 | Tesztlista | Később |

A modulok kapcsolói már most működnek és megmaradnak. Ha egy modulnál minden engedély rendben van, de a funkció még nem készült el, ezt írja ki: „A funkció a N. fázisban készül el.”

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

## Hibaelhárítás

- **A build piros, „Hiányzik a KEYSTORE_BASE64”:** az 1. lépés kimaradt.
- **A build piros, más hibával:** nyisd meg a futást, másold ki a piros lépés végét, és küldd el.
- **A Shizuku nem fut:** nézd meg a **Napló** fület. A **Másolás** gombbal az egész naplót elküldheted.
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
└─ ui/                             Compose felület (Áttekintés, Modulok, Shizuku, Napló)
```
