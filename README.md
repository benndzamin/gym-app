# Teretana: aplikacija za članstvo za više teretana

Jedna aplikacija koju koristi više teretana. Podaci svake teretane su odvojeni, a šta teretana vidi i koristi zavisi od njenog paketa i uključenih opcija.

| Uloga | Šta vidi i radi |
|---|---|
| **Glavni admin** | Sve teretane i vlasnike. Odobrava, dodaje, blokira i briše teretane i klijente, uređuje pakete, a za svaku teretanu bira paket, pojedine opcije i reklame. Kad otvori teretanu, vidi i mijenja njenog vlasnika, radnike i članove. |
| **Vlasnik teretane** | Prijavi teretanu u aplikaciji i čeka odobrenje. Zatim vodi članove, članarine, račune radnika i podatke o teretani, i može raditi na recepciji. |
| **Radnik** | Skener na ulazu, dodavanje člana uz uplatu, produženje članarine, ručni ulaz i današnji ulazi. |
| **Član** | Kod za ulaz, članarinu, historiju ulazaka, podatke o teretani i profil. |

Član **ne bira teretanu**. Nakon registracije vidi „Nisi član nijedne teretane" i svoj lični kod. Kad mu recepcija upiše prvu uplatu, teretana se pojavi sama. Kad članarina istekne, i dalje vidi svoju teretanu.

Ponovni ulaz istog člana unutar 90 minuta **ne blokira** ulaz: radnik dobije upozorenje i sam odlučuje.

## Paketi i opcije

| Paket | Računi radnika |
|---|---|
| Free | samo vlasnik |
| Basic | 1 |
| Pro | do 5 |
| Full | bez ograničenja |

Glavni admin može promijeniti svaki paket, a na pojedinoj teretani i svaku opciju posebno. Izmjena paketa ne briše posebne izmjene na teretani.

**Prekidači koji se već čuvaju, ali još ne mijenjaju izgled aplikacije:** logo i boje teretane, bar kod na telefonu člana (skener ga već čita), reklame, podsjetnik prije isteka, fotografije članova, ikona teretane na telefonu, online plaćanje i vlastita aplikacija.

## Struktura projekta

```
app/                 MainActivity, izbor ekrana prema ulozi, App Check
core/domain/         paketi, opcije, ograničenja i kod za ulaz (zajednički kod za Android i iOS)
core/designsystem/   tema, fontovi, ikone, zajedničke komponente, crtanje QR koda
core/data/           modeli, čitanje i upis u Firestore, TOTP, čuvanje ključa za kod
feature/auth/        izbor računa, prijava, registracija, potvrda e-maila, lozinka
feature/member/      ekrani člana i ekrani bez teretane (prijava teretane, čekanje odobrenja)
feature/staff/       recepcija
feature/admin/       vlasnik teretane
feature/platform/    glavni admin
firestore.rules      sigurnosna pravila baze
firestore-tests/     testovi pravila
functions/           stara verzija servera, NE KORISTI SE i ne odgovara novim podacima
```

Tehnologije: Kotlin, Jetpack Compose, Hilt, CameraX + ML Kit, ZXing, Firebase Auth, Firestore i App Check. minSdk 26, compileSdk 37.1.

## Podaci

```
platformAdmins/{uid}      glavni admini, dodaju se samo ručno u konzoli
users/{uid}               osoba; homeGymId = gdje je član, staffGymId = gdje radi
emailIndex/{email}        pronalazak osobe po e-mailu
qrSecrets/{uid}           ključ za kod za ulaz
gymAccounts/{uid}         račun koji je napravila teretana, ulazi bez potvrde e-maila
testAccounts/{uid}        probna prijava, označava je samo glavni admin
gymRequests/{uid}         prijave teretana, jedna po računu
packages/{ključ}          izmijenjeni paketi
blocked/{uid}             blokirani i obrisani računi
auditLog/                 radnje glavnog admina
gyms/{id}                 teretana, paket, opcije
gyms/{id}/state, staff, members, plans, payments, checkins
```

## Sigurnost

- Aplikacija nema svoj server. Provjere ulaza i uplate rade na telefonu osoblja, a `firestore.rules` određuje ko šta smije pročitati i upisati, uključujući ograničenja paketa. Član nastaje samo zajedno s uplatom.
- Kod za ulaz se mijenja svakih 30 sekundi i radi bez interneta. Iskorišten kod ne vrijedi ponovo. Za provjeru koda osoblje čita ključ člana, pa osoblju teretane treba vjerovati.
- Kad skener nema internet, sken se sačuva i pošalje kad se mreža vrati.

### Šta traži plaćeni Blaze plan

Sve gore radi na besplatnom Spark planu. Blaze postaje potreban za:

- **Potpuno brisanje tuđe prijave.** Sada se podaci obrišu, a račun ostane blokiran, pa se isti e-mail ne može ponovo registrovati.
- **Promjenu tuđeg e-maila za prijavu ili tuđe lozinke.** Sada osoba dobije link i sama postavi novu lozinku.
- **Potvrdu broja telefona SMS-om.**
- **Provjeru koda na serveru**, bez čitanja ključa člana na telefonu osoblja.

---

## Prvo pokretanje

### 1. Android Studio

Otvori projekat, prihvati instalaciju **Android SDK Platform 37.1** ako je ponudi i sačekaj Gradle sync. Bez Firebasea aplikacija pokazuje ekran „Firebase nije podešen".

### 2. Firebase projekat

1. [Firebase konzola](https://console.firebase.google.com) > projekat > **Add app > Android**, package name **`com.benndzamin.gymapp`**.
2. Preuzmi **`google-services.json`** i stavi ga u folder **`app/`**. Fajl se ne šalje na git.
3. **Authentication > Sign-in method**: uključi **Email/Password**. U **Templates** prevedi e-mailove na bosanski.
4. **Firestore Database > Create database**: production mode, lokacija **`eur3 (Europe)`**.

### 3. Pravila i indeksi

```bash
npm install -g firebase-tools
firebase login
cp .firebaserc.example .firebaserc      # upiši ID svog Firebase projekta
firebase deploy --only firestore
```

> **Prelazak sa stare verzije:** nova pravila zatvaraju stare podatke (članarine, uplate i ulaze iz verzije za jednu teretanu). Oni ostaju u bazi, ali se ne prenose u novu strukturu. Stara verzija aplikacije prestaje raditi s novim pravilima.

### 4. Glavni admin

1. Registruj se u aplikaciji i potvrdi e-mail.
2. U konzoli otvori **Authentication > Users** i kopiraj svoj **User UID**.
3. U **Firestore** napravi kolekciju **`platformAdmins`** i u njoj dokument čiji je ID taj UID. Dokument može biti prazan.
4. Ponovo otvori aplikaciju.

### 5. Prva teretana

1. Vlasnik se registruje, izabere **Imam teretanu** i pošalje prijavu. Glavni admin je odobri i odabere paket. Glavni admin može teretanu dodati i sam.
2. Vlasnik u **Članarine** doda vrste članarina, a u **Radnici** napravi račun radniku. Radnik dobije e-mail da postavi lozinku.
3. Član se registruje i pokaže lični kod na recepciji. Osoblje izabere **Članovi > Dodaj člana**, skenira kod ili upiše e-mail i potvrdi uplatu.
4. Ako član nema račun, osoblje mu ga napravi pri istom koraku i preda mu lozinku. Taj račun radi bez potvrde e-maila. Ko se sam registruje, mora potvrditi e-mail.

---

## App Check (prije objave na Google Play)

1. Firebase konzola > **App Check** > registruj aplikaciju s **Play Integrity**.
2. Debug verzija ispiše token u Logcat (traži `DebugAppCheckProvider`). Dodaj ga u **Manage debug tokens**.
3. Kad metrike pokažu da ispravni zahtjevi prolaze, uključi Enforce za Firestore i Authentication.

## Logo

Logo se **za sada ne koristi** u aplikaciji. Mjesto za njega:

- **`app/src/main/res/drawable-nodpi/logo.jpg`**: logo je već ovdje (premješten iz korijena projekta). U kodu je dostupan kao `R.drawable.logo`. Za ikonu je bolji PNG s providnom pozadinom, ako ga imaš.
- **Ikona aplikacije i splash**: sada je privremena QR ikona (`app/src/main/res/drawable/ic_launcher_foreground.xml` i `ic_splash.xml`). Kad bude vrijeme: Android Studio > desni klik na `app` > **New > Image Asset** > Launcher Icons (Adaptive), izaberi logo. Za splash zamijeni `ic_splash.xml` (ikona 108 dp, sadržaj u sredini 72 dp).

## Probni podaci

Debug verzija sama jednom napuni bazu kad je otvori glavni admin: 10 teretana (`gyms/proba-01` do `proba-10`), 99 ljudi s prijavom `proba-...@example.com` i lozinkom iz `TestData.kt`. Prijave su zapisane u `testAccounts` i ulaze bez potvrde e-maila. Release verzija ovo nema.

**Prije prvih pravih teretana ovo se mora obrisati** (`TestData.remove`), jer je lozinka svima poznata.

## Testovi

```bash
./gradlew :core:domain:jvmTest                    # paketi, ograničenja, kod za ulaz
cd firestore-tests && npm install && npm test     # pravila baze (traži Java 25)
```

Test cijelog puta (prijava teretane, odobrenje, uplata, ulaz, brisanje) radi s lokalnim Firebaseom, a preskače se kad on nije pokrenut:

```bash
firebase emulators:start --only auth,firestore --project demo-gym
./gradlew :core:data:testDebugUnitTest :app:testDebugUnitTest
```

## Šta slijedi

1. Novi izgled iz odobrenog dizajna, s logom i bojama svake teretane, bar kodom i mjestom za reklame.
2. Podsjetnik prije isteka i fotografije članova.
3. Test na telefonima i Google Play, zatim iOS.
4. Online plaćanje.
