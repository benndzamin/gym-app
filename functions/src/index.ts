/**
 * Cloud Functions za teretanu.
 *
 * Pravilo: aplikacija samo ČITA iz Firestorea. Sve što mijenja članarinu, ulaz ili ulogu
 * prolazi kroz ove funkcije, koje provjeravaju ulogu iz tokena (custom claim `role`).
 */
import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { FieldValue, Timestamp, getFirestore } from "firebase-admin/firestore";
import { setGlobalOptions } from "firebase-functions/v2";
import { CallableRequest, HttpsError, onCall } from "firebase-functions/v2/https";
import { defineString } from "firebase-functions/params";
import { randomBytes, randomInt } from "node:crypto";
import { matchStep, parsePayload } from "./totp.js";

initializeApp();
const db = getFirestore();

setGlobalOptions({ region: "europe-west3", maxInstances: 10 });

/** E-mail osobe koja smije jednom sebi dodijeliti ulogu admina (pita se pri deployu). */
const BOOTSTRAP_ADMIN_EMAIL = defineString("BOOTSTRAP_ADMIN_EMAIL", {
  description: "E-mail prvog administratora (mora biti registrovan i potvrđen u aplikaciji)",
});

/** Član se računa kao "u teretani" ovoliko minuta nakon skeniranja. */
const PRESENCE_MINUTES = 90;
/** Najstariji offline sken koji server još prihvata (skener bez mreže šalje kasnije). */
const MAX_OFFLINE_AGE_MS = 12 * 60 * 60 * 1000;

type Role = "admin" | "staff" | "member";
const ROLES: Role[] = ["admin", "staff", "member"];

// App Check: dok se ne podesi u Firebase konzoli, ostavi false (vidi README, korak "App Check").
const enforceAppCheck = false;

// ---------- pomoćne ----------

function requireAuth(req: CallableRequest): { uid: string; role: Role | undefined; email?: string; verified: boolean } {
  if (!req.auth) throw new HttpsError("unauthenticated", "Prijava je potrebna.");
  const token = req.auth.token;
  return {
    uid: req.auth.uid,
    role: token.role as Role | undefined,
    email: token.email,
    verified: token.email_verified === true,
  };
}

function requireRole(req: CallableRequest, ...allowed: Role[]) {
  const who = requireAuth(req);
  if (!who.role || !allowed.includes(who.role)) {
    throw new HttpsError("permission-denied", "Nemate dozvolu za ovu radnju.");
  }
  return who;
}

function str(v: unknown, field: string, max = 200): string {
  if (typeof v !== "string" || v.trim().length === 0 || v.length > max) {
    throw new HttpsError("invalid-argument", `Neispravno polje: ${field}`);
  }
  return v.trim();
}

async function audit(actorUid: string, action: string, data: Record<string, unknown>) {
  await db.collection("auditLog").add({ actorUid, action, ...data, at: FieldValue.serverTimestamp() });
}

async function userName(uid: string): Promise<string> {
  const snap = await db.doc(`users/${uid}`).get();
  return (snap.get("name") as string | undefined) ?? "";
}

// ---------- registracija i uloge ----------

/**
 * Poziva se odmah nakon registracije. Pravi profil člana i daje ulogu "member".
 * Ne mijenja ulogu ako je korisnik već radnik ili admin.
 */
export const completeRegistration = onCall({ enforceAppCheck }, async (req) => {
  const who = requireAuth(req);
  const name = str(req.data?.name, "name", 80);
  const phone = typeof req.data?.phone === "string" ? req.data.phone.trim().slice(0, 30) : "";

  const userRef = db.doc(`users/${who.uid}`);
  const counterRef = db.doc("counters/members");
  const role = await db.runTransaction(async (tx) => {
    const [user, counter] = await Promise.all([tx.get(userRef), tx.get(counterRef)]);
    if (user.exists) {
      tx.update(userRef, { name, phone, nameLower: name.toLowerCase() });
      return (user.get("role") as Role) ?? "member";
    }
    const next = ((counter.get("next") as number | undefined) ?? 1);
    tx.set(counterRef, { next: next + 1 }, { merge: true });
    tx.set(userRef, {
      name,
      nameLower: name.toLowerCase(),
      email: who.email ?? "",
      phone,
      photoUrl: null,
      role: "member",
      memberNo: next,
      activeUntil: null,
      planName: null,
      mustChangePassword: false,
      createdAt: FieldValue.serverTimestamp(),
    });
    return "member" as Role;
  });

  if (!who.role) await getAuth().setCustomUserClaims(who.uid, { role });
  return { role };
});

/** Prvi admin: samo e-mail iz BOOTSTRAP_ADMIN_EMAIL, potvrđen, i samo dok admin ne postoji. */
export const bootstrapAdmin = onCall({ enforceAppCheck }, async (req) => {
  const who = requireAuth(req);
  const allowed = BOOTSTRAP_ADMIN_EMAIL.value().trim().toLowerCase();
  if (!who.verified || !who.email || who.email.toLowerCase() !== allowed) {
    throw new HttpsError("permission-denied", "Ovaj račun ne može postati administrator.");
  }
  const existing = await db.collection("users").where("role", "==", "admin").limit(1).get();
  if (!existing.empty && existing.docs[0].id !== who.uid) {
    throw new HttpsError("failed-precondition", "Administrator već postoji.");
  }
  await getAuth().setCustomUserClaims(who.uid, { role: "admin" });
  await db.doc(`users/${who.uid}`).set({ role: "admin" }, { merge: true });
  await audit(who.uid, "bootstrapAdmin", {});
  return { role: "admin" };
});

/** Admin mijenja ulogu korisnika (npr. postavlja radnika) po e-mailu. */
export const setRole = onCall({ enforceAppCheck }, async (req) => {
  const admin = requireRole(req, "admin");
  const email = str(req.data?.email, "email", 200).toLowerCase();
  const role = req.data?.role as Role;
  if (!ROLES.includes(role)) throw new HttpsError("invalid-argument", "Nepoznata uloga.");

  let target;
  try {
    target = await getAuth().getUserByEmail(email);
  } catch {
    throw new HttpsError("not-found", "Nema korisnika s tim e-mailom. Neka se prvo registruje u aplikaciji.");
  }
  if (target.uid === admin.uid && role !== "admin") {
    throw new HttpsError("failed-precondition", "Ne možete sebi oduzeti ulogu administratora.");
  }
  await getAuth().setCustomUserClaims(target.uid, { role });
  await db.doc(`users/${target.uid}`).set({ role }, { merge: true });
  // Odjavi s drugih uređaja da nova uloga odmah važi.
  await getAuth().revokeRefreshTokens(target.uid);
  await audit(admin.uid, "setRole", { targetUid: target.uid, role });
  return { uid: target.uid, role };
});

/** Admin postavlja privremenu lozinku (član je mora promijeniti pri prvoj prijavi). */
export const setTempPassword = onCall({ enforceAppCheck }, async (req) => {
  const admin = requireRole(req, "admin");
  const uid = str(req.data?.uid, "uid", 128);
  const password = `GYM-${randomInt(1000, 10000)}${randomInt(10, 100)}`;
  await getAuth().updateUser(uid, { password });
  await getAuth().revokeRefreshTokens(uid);
  await db.doc(`users/${uid}`).set({ mustChangePassword: true }, { merge: true });
  await audit(admin.uid, "setTempPassword", { targetUid: uid });
  return { password };
});

/** Član je promijenio lozinku: skida oznaku za obaveznu promjenu. */
export const passwordChanged = onCall({ enforceAppCheck }, async (req) => {
  const who = requireAuth(req);
  await db.doc(`users/${who.uid}`).set({ mustChangePassword: false }, { merge: true });
  return { ok: true };
});

// ---------- QR ----------

/**
 * Izdaje novi tajni ključ za QR kod. Poziva se pri prvoj prijavi na uređaju.
 * Novi ključ poništava stari (promjena uređaja).
 */
export const issueQrSecret = onCall({ enforceAppCheck }, async (req) => {
  const who = requireAuth(req);
  if (!who.verified) throw new HttpsError("failed-precondition", "Prvo potvrdite e-mail.");
  const user = await db.doc(`users/${who.uid}`).get();
  if (!user.exists) throw new HttpsError("failed-precondition", "Profil ne postoji.");
  const secret = randomBytes(32);
  await db.doc(`qrSecrets/${who.uid}`).set({
    secret: secret.toString("base64"),
    lastStep: 0,
    issuedAt: FieldValue.serverTimestamp(),
  });
  return { secret: secret.toString("base64") };
});

interface CheckInResult {
  result: "allowed" | "repeat" | "denied";
  reason: string | null;
  member: {
    uid: string;
    name: string;
    memberNo: number | null;
    photoUrl: string | null;
    planName: string | null;
    activeUntil: number | null;
  } | null;
  previousAt: number | null;
  at: number;
}

/**
 * Provjera ulaza. Poziva je radnik (ili admin) nakon skeniranja.
 * data: { payload?: "GYM1.<uid>.<kod>", uid?: string (ručni unos), requestId: string, scannedAt?: ms }
 *
 * - Kod se provjerava uz ±1 korak i može se iskoristiti samo jednom.
 * - Članarina mora biti aktivna.
 * - Ponovni ulaz unutar 90 min NE blokira: rezultat je "repeat" i radnik vidi upozorenje.
 * - Isti requestId vraća isti rezultat (sigurno ponavljanje nakon prekida mreže).
 */
export const checkIn = onCall({ enforceAppCheck, minInstances: 0 }, async (req): Promise<CheckInResult> => {
  const staff = requireRole(req, "staff", "admin");
  const requestId = str(req.data?.requestId, "requestId", 64);
  if (!/^[A-Za-z0-9_-]+$/.test(requestId)) throw new HttpsError("invalid-argument", "Neispravan requestId.");

  const now = Date.now();
  let scannedAt = typeof req.data?.scannedAt === "number" ? req.data.scannedAt : now;
  if (scannedAt > now + 60_000 || now - scannedAt > MAX_OFFLINE_AGE_MS) scannedAt = now;

  let uid: string;
  let code: string | null = null;
  if (typeof req.data?.payload === "string") {
    const parsed = parsePayload(req.data.payload);
    if (!parsed) {
      return { result: "denied", reason: "Ovo nije QR kod ove teretane.", member: null, previousAt: null, at: scannedAt };
    }
    uid = parsed.uid;
    code = parsed.code;
  } else {
    uid = str(req.data?.uid, "uid", 128); // ručni unos: radnik je odabrao člana s liste
  }

  const checkinRef = db.doc(`checkins/${requestId}`);
  const userRef = db.doc(`users/${uid}`);
  const secretRef = db.doc(`qrSecrets/${uid}`);
  const staffName = await userName(staff.uid);

  const recent = await db
    .collection("checkins")
    .where("uid", "==", uid)
    .where("at", ">=", Timestamp.fromMillis(scannedAt - PRESENCE_MINUTES * 60_000))
    .orderBy("at", "desc")
    .limit(5)
    .get();

  return db.runTransaction(async (tx) => {
    const existing = await tx.get(checkinRef);
    if (existing.exists) return existing.get("response") as CheckInResult;

    const [user, secretDoc] = await Promise.all([tx.get(userRef), code ? tx.get(secretRef) : Promise.resolve(null)]);

    const activeUntil = (user.get("activeUntil") as Timestamp | null | undefined) ?? null;
    const member = user.exists
      ? {
          uid,
          name: (user.get("name") as string) ?? "",
          memberNo: (user.get("memberNo") as number | undefined) ?? null,
          photoUrl: (user.get("photoUrl") as string | null | undefined) ?? null,
          planName: (user.get("planName") as string | null | undefined) ?? null,
          activeUntil: activeUntil ? activeUntil.toMillis() : null,
        }
      : null;

    let result: CheckInResult["result"] = "allowed";
    let reason: string | null = null;
    let usedStep: number | null = null;

    if (!member) {
      result = "denied";
      reason = "Član nije pronađen.";
    } else if (code) {
      const secretB64 = secretDoc?.get("secret") as string | undefined;
      const lastStep = (secretDoc?.get("lastStep") as number | undefined) ?? 0;
      usedStep = secretB64 ? matchStep(Buffer.from(secretB64, "base64"), code, scannedAt) : null;
      if (usedStep === null) {
        result = "denied";
        reason = "Kod nije važeći ili je istekao. Neka član osvježi QR.";
      } else if (usedStep <= lastStep) {
        result = "denied";
        reason = "Ovaj kod je već iskorišten.";
      }
    }

    if (result !== "denied" && member) {
      if (!activeUntil || activeUntil.toMillis() < scannedAt) {
        result = "denied";
        reason = activeUntil
          ? `Članarina istekla ${new Date(activeUntil.toMillis()).toLocaleDateString("bs-BA", { timeZone: "Europe/Sarajevo" })}.`
          : "Članarina nije aktivirana.";
      }
    }

    const previous = recent.docs.find((d) => d.get("result") !== "denied");
    const previousAt = previous ? (previous.get("at") as Timestamp).toMillis() : null;
    if (result === "allowed" && previousAt !== null) {
      result = "repeat";
      reason = "Član je već ušao u zadnjih 90 minuta.";
    }

    const response: CheckInResult = { result, reason, member, previousAt, at: scannedAt };

    if (usedStep !== null && result !== "denied") tx.update(secretRef, { lastStep: usedStep });
    tx.set(checkinRef, {
      uid,
      name: member?.name ?? "",
      planName: member?.planName ?? null,
      at: Timestamp.fromMillis(scannedAt),
      staffUid: staff.uid,
      staffName,
      result,
      reason,
      manual: code === null,
      response,
      createdAt: FieldValue.serverTimestamp(),
    });
    return response;
  });
});

// ---------- članarine ----------

/**
 * Radnik/admin evidentira uplatu i produžava članarinu.
 * data: { uid, planId, method: "cash" | "card", requestId }
 * Nova članarina počinje danas ili od kraja trenutne, ako je još aktivna.
 */
export const extendMembership = onCall({ enforceAppCheck }, async (req) => {
  const staff = requireRole(req, "staff", "admin");
  const uid = str(req.data?.uid, "uid", 128);
  const planId = str(req.data?.planId, "planId", 128);
  const method = req.data?.method === "card" ? "card" : "cash";
  const requestId = str(req.data?.requestId, "requestId", 64);

  const membershipRef = db.doc(`memberships/${requestId}`);
  const userRef = db.doc(`users/${uid}`);
  const planRef = db.doc(`plans/${planId}`);
  const staffName = await userName(staff.uid);

  const out = await db.runTransaction(async (tx) => {
    const existing = await tx.get(membershipRef);
    if (existing.exists) return { activeUntil: (existing.get("to") as Timestamp).toMillis() };

    const [user, plan] = await Promise.all([tx.get(userRef), tx.get(planRef)]);
    if (!user.exists) throw new HttpsError("not-found", "Član nije pronađen.");
    if (!plan.exists || plan.get("active") === false) throw new HttpsError("not-found", "Vrsta članarine ne postoji.");

    const now = Date.now();
    const current = (user.get("activeUntil") as Timestamp | null | undefined)?.toMillis() ?? 0;
    const from = Math.max(now, current);
    const days = plan.get("days") as number;
    const to = from + days * 24 * 60 * 60 * 1000;

    tx.set(membershipRef, {
      uid,
      memberName: user.get("name") ?? "",
      planId,
      planName: plan.get("name"),
      price: plan.get("price"),
      days,
      method,
      from: Timestamp.fromMillis(from),
      to: Timestamp.fromMillis(to),
      createdBy: staff.uid,
      createdByName: staffName,
      createdAt: FieldValue.serverTimestamp(),
    });
    tx.update(userRef, { activeUntil: Timestamp.fromMillis(to), planName: plan.get("name"), planId });
    return { activeUntil: to };
  });

  await audit(staff.uid, "extendMembership", { targetUid: uid, planId, requestId });
  return out;
});
