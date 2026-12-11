# Teretana: Android aplikacija za članstvo

Aplikacija za članstvo u teretani s tri uloge:

| Uloga | Šta vidi i radi |
|---|---|
| **Član** | Svoj rotirajući QR kod za ulaz, članarinu (mjesečna/godišnja) i historiju uplata, historiju ulazaka, radno vrijeme i adresu, profil. Član **ne vidi** ko je u teretani. |
| **Radnik** | Skener QR kodova na ulazu (zeleno = dozvoljeno, žuto = upozorenje, crveno = odbijeno), pretraga članova, ručni ulaz, produženje članarine (gotovina/kartica), lista „trenutno unutra" (90 min od skeniranja), današnji ulazi. |
| **Administrator** | Sve što radnik, plus pregled, članovi (link za novu lozinku ili privremena lozinka), radnici, vrste članarina i cijene, statistika, uređivanje radnog vremena i adrese. |

Ponovni ulaz istog člana unutar 90 minuta **ne blokira** ulaz: radnik dobije upozorenje na ekranu („već ušao/la u 17:42") i sam odlučuje.

## Besplatna verzija (trenutna)

Aplikacija radi na besplatnom Spark planu i **ne koristi Cloud Functions**. Dijelovi ovog dokumenta niže koji spominju funkcije, Blaze, `BOOTSTRAP_ADMIN_EMAIL`, privremenu lozinku ili dugi pritisak na verziju odnose se na staru verziju (`functions/` je ostao za kasnije).

- Deploy: `firebase login`, zatim `firebase deploy --only firestore` (pravila i indeksi).
- Prvi administrator: registruj se, pa u Firebase konzoli u **Firestore > users > tvoj dokument** promijeni `role` u `admin` i ponovo otvori aplikaciju.
- Uloge radnika dodjeljuje admin u ekranu **Radnici**.
- Provjera ulaza i upis uplata rade se na telefonu radnika, a štiti ih `firestore.rules`. Radniku se mora vjerovati.

## Tehnologije

- Kotlin, Jetpack Compose, Material 3 (tamna tema iz dizajna: `#0E1012`, akcent `#C8F25A`, fontovi Space Grotesk + Inter)
- Hilt, MVVM (ViewModel + StateFlow), jedan Activity, Navigation Compose
- CameraX + ML Kit (skener), ZXing (crtanje QR koda)
- Firebase Auth (e-mail + lozinka, verifikacija e-maila), Firestore, Cloud Functions (TypeScript, `europe-west3`), App Check
- AGP 9.5, Gradle 9.8, Kotlin 2.4, compileSdk 37.1, minSdk 26

## Struktura projekta

```
app/                 MainActivity, navigacija, splash, App Check
core/designsystem/   tema, boje, fontovi, ikone, zajedničke komponente, QR crtanje
core/data/           modeli, Firebase repozitoriji, TOTP (QR), sigurno čuvanje QR ključa
feature/auth/        prijava, registracija, potvrda e-maila, zaboravljena lozinka, promjena lozinke
feature/member/      ekrani člana (QR, Članarina, Ulasci, Teretana, Profil)
feature/staff/       recepcija (Skener, Članovi + produženje, Unutra, Danas)
feature/admin/       administracija (Pregled, Članovi, Radnici, Članarine, Statistika)
functions/           Cloud Functions (checkIn, extendMembership, setRole, ...)
firestore.rules      sigurnosna pravila baze
```

## Kako QR ulaz radi (sigurnost)

1. Pri prvoj prijavi na telefonu server (`issueQrSecret`) izda članu tajni ključ. Telefon ga čuva šifrovanog ključem iz Android Keystore.
2. QR kod se mijenja svakih 30 s (TOTP, HMAC-SHA256). Sadržaj: `GYM1.<uid>.<kod>`. Računa se na telefonu, pa radi i **bez interneta**.
3. Radnik skenira, a server (`checkIn`) provjerava kod (±30 s), da kod nije već iskorišten, da je članarina aktivna i da li je član već ušao u zadnjih 90 min.
4. Screenshot ne vrijedi (kod istekne, a QR ekran ima `FLAG_SECURE`). Novi ključ na drugom telefonu poništava stari.
5. Aplikacija samo **čita** bazu. Sve izmjene (ulaz, članarina, uloge, lozinke) idu kroz Cloud Functions koje provjeravaju ulogu.
6. Ako skener nema internet, sken se sačuva, ekran je žut („provjera na čekanju"), a WorkManager ga pošalje kad se mreža vrati.

---

## Prvo pokretanje (korak po korak)

### 1. Android Studio

1. `git pull`, pa otvori folder projekta u Android Studiju.
2. Ako Studio ponudi instalaciju **Android SDK Platform 37.1** (ili „compileSdk 37.1"), prihvati.
3. Pričekaj Gradle sync. Projekat se builda i bez Firebasea, ali tada aplikacija pokazuje ekran „Firebase nije podešen".

### 2. Firebase projekat

1. [Firebase konzola](https://console.firebase.google.com) > tvoj projekat > **Add app > Android**.
   - Package name: **`com.benndzamin.gymapp`**
   - Za debug SHA-1: u Android Studiju otvori Gradle panel > `app > Tasks > android > signingReport` (nije obavezno za e-mail prijavu).
2. Preuzmi **`google-services.json`** i stavi ga u folder **`app/`** (pored `app/build.gradle.kts`). Ovaj fajl se ne šalje na git (u `.gitignore` je).
3. **Authentication > Sign-in method**: uključi **Email/Password**.
   - Opcionalno: Authentication > Templates: prevedi e-mailove za potvrdu i reset lozinke na bosanski.
4. **Firestore Database > Create database**: production mode, lokacija **`eur3 (Europe)`** ili `europe-west3`.
5. Cloud Functions traže **Blaze plan** (plaćanje po korištenju; za jednu teretanu trošak je obično u okviru besplatne kvote). Upgrade u konzoli: ⚙ > Usage and billing.

### 3. Deploy pravila i funkcija (jednom, i nakon svake izmjene u `functions/`)

Potrebno: [Node.js 22](https://nodejs.org) i Firebase CLI.

```bash
npm install -g firebase-tools
firebase login
cp .firebaserc.example .firebaserc      # pa upiši ID svog Firebase projekta
cd functions && npm install && cd ..
firebase deploy --only firestore,functions
```

Pri prvom deployu CLI pita **`BOOTSTRAP_ADMIN_EMAIL`**: upiši e-mail s kojim ćeš ti (vlasnik) biti administrator.

### 4. Prvi administrator

1. Pokreni aplikaciju, **registruj se** s e-mailom koji si upisao kao `BOOTSTRAP_ADMIN_EMAIL` i potvrdi e-mail.
2. Prijavi se. Otvorit će se ekran člana.
3. Idi na **Profil** i **drži prst (dugi pritisak) na tekstu „Verzija 0.1.0"** na dnu. Aplikacija te prebaci u administraciju.
   (Ovo radi samo za taj e-mail i samo dok drugi administrator ne postoji.)

### 5. Podešavanje teretane (kao admin)

1. **Pregled > Radno vrijeme, adresa i kontakt**: upiši naziv, adresu, telefon i radno vrijeme.
2. **Članarine > Dodaj vrstu članarine**: npr. „Mjesečna" (30 dana, cijena) i „Godišnja" (365 dana, cijena).
3. **Radnici**: radnik se prvo registruje u aplikaciji, zatim upišeš njegov e-mail i klikneš „Postavi kao radnika".

### 6. Svakodnevni rad

- Član se sam registruje i potvrdi e-mail. Članarina je „čeka uplatu" dok radnik ne evidentira uplatu.
- Radnik: **Članovi** > član > odabere paket i način plaćanja > **Potvrdi uplatu**. Od tada QR otvara ulaz.
- Na ulazu radnik drži **Skener**, član pokaže QR.

---

## App Check (preporučeno prije objave na Google Play)

1. Firebase konzola > **App Check** > registruj Android app s **Play Integrity**.
2. Debug build koristi debug provider: pri pokretanju Logcat ispiše token (traži `DebugAppCheckProvider`). Dodaj ga u App Check > Manage debug tokens.
3. Kad metrike pokažu da legitimni zahtjevi prolaze: u `functions/src/index.ts` postavi `const enforceAppCheck = true`, uključi Enforce za Firestore i Authentication u konzoli, i ponovo deployaj funkcije.

## Logo

Logo se **za sada ne koristi** u aplikaciji. Mjesto za njega:

- **`app/src/main/res/drawable-nodpi/logo.jpg`**: logo je već ovdje (premješten iz korijena projekta). U kodu je dostupan kao `R.drawable.logo`. Za ikonu je bolji PNG s providnom pozadinom, ako ga imaš.
- **Ikona aplikacije i splash**: sada je privremena QR ikona (`app/src/main/res/drawable/ic_launcher_foreground.xml` i `ic_splash.xml`). Kad bude vrijeme: Android Studio > desni klik na `app` > **New > Image Asset** > Launcher Icons (Adaptive), izaberi logo. Za splash zamijeni `ic_splash.xml` (ikona 108 dp, sadržaj u sredini 72 dp).

## Testovi

```bash
./gradlew :core:data:testDebugUnitTest      # TOTP na telefonu (isti vektori kao server)
cd functions && npm test                     # TOTP i parsiranje QR-a na serveru
```

## Lokalno testiranje s emulatorom (opcionalno)

```bash
firebase emulators:start --only auth,firestore,functions
```

## Šta dolazi kasnije

- Online plaćanje članarine (struktura uplata u `memberships` je spremna za to: `method` može dobiti novu vrijednost).
- Fotografija člana na ekranu radnika (polje `photoUrl` već postoji).
- Baseline Profiles i Crashlytics, pa interni test na Google Playu.
- Podsjetnik članu 3 dana prije isteka (push notifikacija).
