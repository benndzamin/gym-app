// Provjerava firestore.rules na lokalnoj bazi. Pokretanje: npm test
import { after, before, beforeEach, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import {
  collection, collectionGroup, deleteDoc, doc, getDoc, getDocs, query, setDoc, Timestamp, updateDoc, where, writeBatch,
} from 'firebase/firestore';

let env;
const DAY = 24 * 60 * 60 * 1000;
const soon = (days) => Timestamp.fromMillis(Date.now() + days * DAY);
const mail = (uid) => `${uid}@primjer.ba`;
const db = (uid, email_verified = true) => env.authenticatedContext(uid, { email: mail(uid), email_verified }).firestore();

const person = (uid, extra = {}) => ({
  name: uid, nameLower: uid, email: mail(uid), phone: '', photoUrl: null,
  homeGymId: null, staffGymId: null, createdAt: Timestamp.now(), ...extra,
});
const gym = (extra = {}) => ({
  name: 'A', status: 'active', package: 'basic', requestedPackage: null,
  settings: { options: ['branding'], ads: false, entryCode: 'qr', maxWorkers: 1, maxMembers: 3 }, ...extra,
});
const staff = (role, extra = {}) => ({
  role, name: 'x', email: 'x', canTakePayments: true, canEnterManually: true, addedAt: Timestamp.now(), ...extra,
});
const member = (uid, no, extra = {}) => ({
  name: uid, nameLower: uid, email: mail(uid), phone: '', memberNo: no, activeUntil: soon(10),
  planId: 'p', planName: 'Mjesečna', lastPaymentId: 'old', joinedAt: Timestamp.now(), ...extra,
});
const payment = (uid, by, to) => ({
  uid, memberName: uid, planId: 'p', planName: 'Mjesečna', price: 50, days: 30, method: 'cash',
  from: Timestamp.now(), to, createdBy: by, createdByName: by, createdAt: Timestamp.now(),
});

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-gym',
    firestore: { rules: readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8') },
  });
});
after(() => env.cleanup());

// Teretana A: ownerA, workA (Basic 1/1), član maja. Teretana B: ownerB, član ena. novi: bez teretane. boss: glavni admin.
beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const d = ctx.firestore();
    const put = (path, data) => setDoc(doc(d, path), data);
    await Promise.all([
      put('platformAdmins/boss', {}),
      put('users/boss', person('boss')),
      put('users/ownerA', person('ownerA', { staffGymId: 'A' })),
      put('users/workA', person('workA', { staffGymId: 'A' })),
      put('users/ownerB', person('ownerB', { staffGymId: 'B' })),
      put('users/maja', person('maja', { homeGymId: 'A' })),
      put('users/ena', person('ena', { homeGymId: 'B' })),
      put('users/novi', person('novi')),
      put('emailIndex/novi@primjer.ba', { uid: 'novi' }),
      put('gyms/A', gym()),
      put('gyms/A/state/counters', { workers: 1, members: 1, nextMemberNo: 8, last: 'maja' }),
      put('gyms/A/staff/ownerA', staff('owner')),
      put('gyms/A/staff/workA', staff('worker')),
      put('gyms/A/members/maja', member('maja', 7)),
      put('gyms/A/plans/p', { name: 'Mjesečna', price: 50, days: 30, active: true }),
      put('gyms/A/payments/old', payment('maja', 'ownerA', soon(10))),
      put('gyms/A/checkins/c1', { uid: 'maja', staffUid: 'workA', result: 'allowed', manual: false }),
      put('gyms/B', gym({ name: 'B' })),
      put('gyms/B/state/counters', { workers: 0, members: 1, nextMemberNo: 2, last: 'ena' }),
      put('gyms/B/staff/ownerB', staff('owner')),
      put('gyms/B/members/ena', member('ena', 1)),
      put('gyms/B/payments/old', payment('ena', 'ownerB', soon(10))),
      put('qrSecrets/maja', { secret: 's', lastStep: 5, issuedAt: Timestamp.now() }),
    ]);
  });
});

const admin = (fn) => env.withSecurityRulesDisabled((ctx) => fn(ctx.firestore()));

/** Prva uplata, isto kao u aplikaciji: uplata + član + brojač + teretana u profilu. */
function firstPayment(as, uid, { no = 8, members = 2, skip = [] } = {}) {
  const d = db(as);
  const b = writeBatch(d);
  const to = soon(30);
  if (!skip.includes('payment')) b.set(doc(d, 'gyms/A/payments/new'), payment(uid, as, to));
  b.set(doc(d, `gyms/A/members/${uid}`), member(uid, no, { activeUntil: to, lastPaymentId: 'new' }));
  if (!skip.includes('counters')) b.update(doc(d, 'gyms/A/state/counters'), { members, nextMemberNo: no + 1, last: uid });
  b.update(doc(d, `users/${uid}`), { homeGymId: 'A' });
  return b.commit();
}

function hire(as, uid, gymId, workers, role = 'worker') {
  const d = db(as);
  const b = writeBatch(d);
  b.set(doc(d, `gyms/${gymId}/staff/${uid}`), staff(role));
  b.update(doc(d, `gyms/${gymId}/state/counters`), { workers, last: uid });
  b.update(doc(d, `users/${uid}`), { staffGymId: gymId });
  return b.commit();
}

function fire(as, uid, gymId, workers) {
  const d = db(as);
  const b = writeBatch(d);
  b.delete(doc(d, `gyms/${gymId}/staff/${uid}`));
  b.update(doc(d, `gyms/${gymId}/state/counters`), { workers, last: uid });
  b.update(doc(d, `users/${uid}`), { staffGymId: null });
  return b.commit();
}

test('teretana ne vidi podatke druge teretane', async () => {
  const b = db('ownerB');
  await assertFails(getDoc(doc(b, 'gyms/A')));
  for (const c of ['members', 'payments', 'checkins', 'plans', 'staff']) {
    await assertFails(getDocs(collection(b, `gyms/A/${c}`)));
    await assertFails(getDocs(collectionGroup(b, c)));
  }
  await assertSucceeds(getDocs(collection(b, 'gyms/B/members')));
  await assertFails(updateDoc(doc(b, 'gyms/A'), { name: 'X' }));
  await assertFails(setDoc(doc(b, 'gyms/A/plans/x'), { name: 'x', price: 1, days: 1 }));
});

test('kod člana čita samo osoblje njegove teretane', async () => {
  await assertSucceeds(getDoc(doc(db('workA'), 'qrSecrets/maja')));
  await assertSucceeds(updateDoc(doc(db('workA'), 'qrSecrets/maja'), { lastStep: 6 }));
  await assertFails(updateDoc(doc(db('workA'), 'qrSecrets/maja'), { lastStep: 6 }));
  await assertFails(getDoc(doc(db('ownerB'), 'qrSecrets/maja')));
  await assertFails(getDoc(doc(db('ena'), 'qrSecrets/maja')));
});

test('član vidi samo svoje', async () => {
  const m = db('maja');
  await assertSucceeds(getDoc(doc(m, 'gyms/A')));
  await assertSucceeds(getDocs(collection(m, 'gyms/A/plans')));
  await assertSucceeds(getDoc(doc(m, 'gyms/A/members/maja')));
  await assertSucceeds(getDocs(query(collection(m, 'gyms/A/payments'), where('uid', '==', 'maja'))));
  await assertFails(getDocs(collection(m, 'gyms/A/payments')));
  await assertFails(getDocs(collection(m, 'gyms/A/members')));
  await assertFails(getDocs(collection(m, 'gyms/A/checkins')));
  await assertFails(getDoc(doc(m, 'gyms/B')));
  await assertFails(getDocs(collection(m, 'gyms')));
  await assertFails(getDoc(doc(m, 'users/ena')));
});

test('niko sebi ne može dati teretanu, članarinu ni posao', async () => {
  const n = db('novi');
  await assertFails(updateDoc(doc(n, 'users/novi'), { homeGymId: 'A' }));
  await assertFails(updateDoc(doc(n, 'users/novi'), { staffGymId: 'A' }));
  await assertFails(setDoc(doc(n, 'gyms/A/members/novi'), member('novi', 8)));
  await assertFails(setDoc(doc(n, 'gyms/A/staff/novi'), staff('owner')));
  await assertFails(setDoc(doc(n, 'platformAdmins/novi'), {}));
  await assertFails(setDoc(doc(n, 'gyms/X'), gym()));
  await assertFails(updateDoc(doc(db('maja'), 'gyms/A/members/maja'), { activeUntil: soon(999) }));
  await assertSucceeds(updateDoc(doc(db('maja'), 'gyms/A/members/maja'), { name: 'Maja T', nameLower: 'maja t' }));
});

test('novi profil nema teretanu, a blokiran se ne može vratiti', async () => {
  const p = db('svjez');
  await assertFails(setDoc(doc(p, 'users/svjez'), person('svjez', { homeGymId: 'A' })));
  await assertFails(setDoc(doc(p, 'users/svjez'), person('svjez', { email: 'tudji@primjer.ba' })));
  await assertSucceeds(setDoc(doc(p, 'users/svjez'), person('svjez')));
  await assertSucceeds(setDoc(doc(p, 'emailIndex/svjez@primjer.ba'), { uid: 'svjez' }));
  await assertFails(setDoc(doc(p, 'emailIndex/drugi@primjer.ba'), { uid: 'svjez' }));
  await admin((d) => setDoc(doc(d, 'blocked/los'), {}));
  await assertFails(setDoc(doc(db('los'), 'users/los'), person('los')));
});

test('radnik nađe osobu po e-mailu, ali ne može listati sve', async () => {
  const w = db('workA');
  await assertSucceeds(getDoc(doc(w, 'emailIndex/novi@primjer.ba')));
  await assertSucceeds(getDoc(doc(w, 'users/novi')));
  await assertFails(getDocs(collection(w, 'emailIndex')));
  await assertFails(getDocs(collection(w, 'users')));
  await assertFails(getDoc(doc(db('maja'), 'emailIndex/novi@primjer.ba')));
  await assertSucceeds(getDoc(doc(db('novi'), 'emailIndex/novi@primjer.ba')));
});

test('profil iz stare verzije (bez polja o teretani) može postati radnik i član', async () => {
  await admin((d) => setDoc(doc(d, 'users/novi'), { name: 'novi', email: mail('novi'), role: 'member' }));
  await assertSucceeds(hire('ownerB', 'novi', 'B', 1));
  await assertSucceeds(firstPayment('ownerA', 'novi'));
});

test('prva uplata: teretana se pojavi članu (vlasnik)', () => assertSucceeds(firstPayment('ownerA', 'novi')));
test('prva uplata: teretana se pojavi članu (radnik)', () => assertSucceeds(firstPayment('workA', 'novi')));
test('radnik druge teretane ne može upisati uplatu', () => assertFails(firstPayment('ownerB', 'novi')));
test('nema članstva bez uplate', () => assertFails(firstPayment('workA', 'novi', { skip: ['payment'] })));
test('nema članstva mimo brojača', () => assertFails(firstPayment('workA', 'novi', { skip: ['counters'] })));

test('radnik bez prava na uplate ne upisuje uplate ni ručni ulaz', async () => {
  await admin((d) => updateDoc(doc(d, 'gyms/A/staff/workA'), { canTakePayments: false, canEnterManually: false }));
  await assertFails(firstPayment('workA', 'novi'));
  const entry = (manual) => ({ uid: 'maja', staffUid: 'workA', result: 'allowed', manual });
  await assertFails(setDoc(doc(db('workA'), 'gyms/A/checkins/x'), entry(true)));
  await assertSucceeds(setDoc(doc(db('workA'), 'gyms/A/checkins/y'), entry(false)));
});

test('ograničenje broja članova', async () => {
  await admin((d) => updateDoc(doc(d, 'gyms/A'), { 'settings.maxMembers': 1 }));
  await assertFails(firstPayment('ownerA', 'novi'));
  await admin((d) => updateDoc(doc(d, 'gyms/A'), { 'settings.maxMembers': -1 }));
  await assertSucceeds(firstPayment('ownerA', 'novi'));
});

test('produženje traži novu uplatu, a uplata se ne mijenja', async () => {
  const d = db('workA');
  const ref = doc(d, 'gyms/A/members/maja');
  await assertFails(updateDoc(ref, { activeUntil: soon(99) }));
  await assertFails(updateDoc(ref, { activeUntil: soon(99), lastPaymentId: 'old' }));
  const to = soon(40);
  const b = writeBatch(d);
  b.set(doc(d, 'gyms/A/payments/p2'), payment('maja', 'workA', to));
  b.update(ref, { activeUntil: to, lastPaymentId: 'p2' });
  await assertSucceeds(b.commit());
  await assertFails(updateDoc(doc(d, 'gyms/A/payments/p2'), { price: 1 }));
  await assertFails(deleteDoc(doc(d, 'gyms/A/payments/p2')));
});

test('ograničenje broja radnika', async () => {
  await assertFails(hire('ownerA', 'novi', 'A', 2)); // Basic: već ima jednog
  await assertFails(hire('ownerA', 'novi', 'A', 1)); // lažan brojač
  await assertSucceeds(hire('ownerB', 'novi', 'B', 1));
  await assertFails(hire('workA', 'maja', 'A', 2));
  await assertFails(hire('ownerB', 'workA', 'B', 2)); // već radi u A
});

test('radnik se ukloni pa se doda drugi', async () => {
  await assertFails(updateDoc(doc(db('ownerA'), 'gyms/A/state/counters'), { workers: 0 }));
  await assertFails(updateDoc(doc(db('ownerA'), 'gyms/A/state/counters'), { workers: 0, last: 'workA' }));
  await assertFails(fire('ownerA', 'ownerA', 'A', 0));
  await assertSucceeds(fire('ownerA', 'workA', 'A', 0));
  await assertSucceeds(hire('ownerA', 'novi', 'A', 1));
});

test('vlasnik ne može napraviti drugog vlasnika', () => assertFails(hire('ownerB', 'novi', 'B', 1, 'owner')));

test('vlasnik ne mijenja paket, opcije, reklame ni status', async () => {
  const ref = doc(db('ownerA'), 'gyms/A');
  await assertSucceeds(updateDoc(ref, { name: 'Novo ime', note: 'Zatvoreno', requestedPackage: 'pro' }));
  await assertSucceeds(updateDoc(ref, { brand: { primary: '#0B5D4B' } }));
  await assertFails(updateDoc(ref, { package: 'full' }));
  await assertFails(updateDoc(ref, { 'settings.maxWorkers': -1 }));
  await assertFails(updateDoc(ref, { 'settings.ads': true }));
  await assertFails(updateDoc(ref, { status: 'blocked' }));
  await assertFails(updateDoc(doc(db('workA'), 'gyms/A'), { name: 'X' }));
  await admin((d) => updateDoc(doc(d, 'gyms/A'), { 'settings.options': [] }));
  await assertFails(updateDoc(ref, { brand: { primary: '#FF0000' } }));
});

test('blokirana teretana ne radi, ali osoblje i član vide da je blokirana', async () => {
  await assertSucceeds(updateDoc(doc(db('boss'), 'gyms/A'), { status: 'blocked' }));
  await assertSucceeds(getDoc(doc(db('ownerA'), 'gyms/A')));
  await assertSucceeds(getDoc(doc(db('maja'), 'gyms/A')));
  await assertFails(getDocs(collection(db('ownerA'), 'gyms/A/members')));
  await assertFails(firstPayment('ownerA', 'novi'));
  await assertFails(setDoc(doc(db('workA'), 'gyms/A/checkins/z'), { uid: 'maja', staffUid: 'workA', result: 'allowed', manual: false }));
});

test('ulaz samo za člana te teretane koji nije blokiran', async () => {
  const put = (id, data) => setDoc(doc(db('workA'), `gyms/A/checkins/${id}`), { staffUid: 'workA', manual: false, ...data });
  await assertSucceeds(put('1', { uid: 'maja', result: 'allowed' }));
  await assertFails(put('2', { uid: 'ena', result: 'allowed' }));
  await assertSucceeds(put('3', { uid: 'ena', result: 'denied' }));
  await assertFails(put('4', { uid: 'maja', result: 'allowed', staffUid: 'ownerA' }));
  await admin((d) => setDoc(doc(d, 'blocked/maja'), {}));
  await assertFails(put('5', { uid: 'maja', result: 'allowed' }));
});

const request = (uid, extra = {}) => ({
  gymName: 'Nova', city: 'Zenica', address: '', phone: '', companyId: '', ownerName: uid, ownerEmail: mail(uid),
  status: 'pending', reason: null, createdAt: Timestamp.now(), ...extra,
});

test('prijava teretane: jedna po računu, odobrava samo glavni admin', async () => {
  const n = db('novi');
  await assertFails(setDoc(doc(db('novi', false), 'gymRequests/novi'), request('novi')));
  await assertFails(setDoc(doc(n, 'gymRequests/novi'), request('novi', { status: 'approved' })));
  await assertFails(setDoc(doc(n, 'gymRequests/druga'), request('novi')));
  await assertSucceeds(setDoc(doc(n, 'gymRequests/novi'), request('novi')));
  await assertFails(updateDoc(doc(n, 'gymRequests/novi'), { status: 'approved' }));
  await assertFails(getDocs(collection(n, 'gymRequests')));
  await assertFails(getDoc(doc(db('ownerA'), 'gymRequests/novi')));

  const d = db('boss');
  await assertSucceeds(getDocs(collection(d, 'gymRequests')));
  const b = writeBatch(d);
  b.update(doc(d, 'gymRequests/novi'), { status: 'approved' });
  b.set(doc(d, 'gyms/N'), gym({ name: 'Nova' }));
  b.set(doc(d, 'gyms/N/state/counters'), { workers: 0, members: 0, nextMemberNo: 1, last: '' });
  b.set(doc(d, 'gyms/N/staff/novi'), staff('owner'));
  b.update(doc(d, 'users/novi'), { staffGymId: 'N' });
  b.set(doc(d, 'auditLog/1'), { by: 'boss', action: 'approve' });
  await assertSucceeds(b.commit());
  await assertSucceeds(setDoc(doc(n, 'gyms/N/plans/p'), { name: 'Mjesečna', price: 50, days: 30, active: true }));
  await assertFails(updateDoc(doc(n, 'gymRequests/novi'), { gymName: 'Još jedna', status: 'pending' }));
});

test('odbijena prijava se može ispraviti i poslati ponovo', async () => {
  await admin((d) => setDoc(doc(d, 'gymRequests/novi'), request('novi', { status: 'rejected', reason: 'Fali telefon' })));
  await assertSucceeds(updateDoc(doc(db('novi'), 'gymRequests/novi'), { phone: '061', status: 'pending', reason: null }));
});

test('glavni admin vidi i uređuje sve, a drugi ne mogu', async () => {
  const d = db('boss');
  await assertSucceeds(getDocs(collection(d, 'gyms')));
  await assertSucceeds(getDocs(collection(d, 'users')));
  await assertSucceeds(getDocs(collection(d, 'gyms/A/members')));
  await assertSucceeds(updateDoc(doc(d, 'gyms/A'), { package: 'pro', 'settings.maxWorkers': 5, 'settings.ads': true }));
  await assertSucceeds(setDoc(doc(d, 'packages/basic'), { price: 30 }));
  await assertSucceeds(setDoc(doc(d, 'blocked/maja'), { by: 'boss' }));
  await assertSucceeds(deleteDoc(doc(d, 'users/ena')));
  await assertSucceeds(deleteDoc(doc(d, 'gyms/B')));
  await assertFails(setDoc(doc(db('ownerA'), 'packages/basic'), { price: 0 }));
  await assertFails(getDoc(doc(db('boss', false), 'gymRequests/novi'))); // nepotvrđen e-mail
  await assertFails(getDocs(collection(db('ownerA'), 'gyms')));
  await assertFails(setDoc(doc(db('ownerA'), 'blocked/maja'), {}));
});

test('glavni admin u teretani dodaje člana uz uplatu, članarinu i radnika', async () => {
  await assertSucceeds(firstPayment('boss', 'novi'));
  await assertSucceeds(setDoc(doc(db('boss'), 'gyms/B/plans/x'), { name: 'Godišnja', price: 400, days: 365, active: true }));
  await assertFails(setDoc(doc(db('ownerA'), 'gyms/B/plans/x'), { name: 'Godišnja', price: 1, days: 365, active: true }));
  await assertSucceeds(hire('boss', 'ena', 'B', 1));
});

test('ni glavni admin ne dodaje člana bez uplate', () => assertFails(firstPayment('boss', 'novi', { skip: ['payment'] })));

test('račun koji napravi teretana radi bez potvrde e-maila, a vlastita registracija ne', async () => {
  const mark = (as, uid, gymId = 'A') =>
    setDoc(doc(db(as), `gymAccounts/${uid}`), { gymId, by: as, at: Timestamp.now() });
  const secret = (uid) => setDoc(doc(db(uid, false), `qrSecrets/${uid}`), { secret: 's', lastStep: 0, issuedAt: Timestamp.now() });
  await assertSucceeds(setDoc(doc(db('gost', false), 'users/gost'), person('gost', { addedByGym: 'A' })));
  await assertFails(secret('gost'));
  await assertFails(mark('gost', 'gost'));
  await assertFails(mark('ownerB', 'gost', 'B'));
  await assertFails(mark('ownerB', 'gost', 'A'));
  await assertSucceeds(mark('workA', 'gost'));
  await assertSucceeds(secret('gost'));
  // Ko se sam registrovao, ne može preskočiti potvrdu ni uz pomoć osoblja.
  await assertFails(mark('workA', 'novi'));
  await assertFails(updateDoc(doc(db('novi'), 'users/novi'), { addedByGym: 'A' }));
  await assertFails(secret('novi'));
});

test('glavni admin mijenja podatke i datum člana, a osoblje ne može datum bez uplate', async () => {
  const change = { name: 'Maja Nova', nameLower: 'maja nova', phone: '1', activeUntil: soon(60) };
  await assertSucceeds(updateDoc(doc(db('boss'), 'gyms/A/members/maja'), change));
  await assertFails(updateDoc(doc(db('ownerA'), 'gyms/A/members/maja'), { activeUntil: soon(99) }));
});

test('probne ljude pravi samo glavni admin, i samo s probnom prijavom', async () => {
  await env.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), 'testAccounts/proba1'), { email: 'proba-clan1-1@example.com' }));
  const add = (as, uid) => {
    const d = db(as);
    const b = writeBatch(d);
    b.set(doc(d, `users/${uid}`), person(uid, { homeGymId: 'A' }));
    b.set(doc(d, `gyms/A/members/${uid}`), member(uid, 50));
    b.set(doc(d, `gyms/A/payments/${uid}`), payment(uid, 'ownerA', soon(10)));
    return b.commit();
  };
  await assertSucceeds(add('boss', 'proba1'));
  await assertFails(add('boss', 'stvarna'));
  await assertFails(add('ownerA', 'proba1'));
});

test('probna prijava ulazi bez potvrde e-maila samo ako je odobri glavni admin', async () => {
  const email = 'proba-radnik-01@example.com';
  const tester = (uid, address = email) => env.authenticatedContext(uid, { email: address, email_verified: false }).firestore();
  const mark = (as, uid, address = email) => setDoc(doc(as, `testAccounts/${uid}`), { email: address, at: Timestamp.now() });

  await assertFails(mark(tester('t'), 't'));
  await assertFails(mark(db('ownerA'), 't'));
  await assertFails(mark(db('boss'), 't', 'stvarna@primjer.ba'));
  await env.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), 'gyms/A/staff/t'), staff('worker')));
  await assertFails(getDocs(collection(tester('t'), 'gyms/A/members')));
  await assertSucceeds(mark(db('boss'), 't'));
  await assertSucceeds(getDocs(collection(tester('t'), 'gyms/A/members')));
  await assertFails(getDocs(collection(tester('t'), 'gyms/B/members')));

  // Probna prijava ne može biti glavni admin, a oznaka ne vrijedi za drugu adresu.
  await env.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), 'platformAdmins/t'), {}));
  await assertFails(getDocs(collection(tester('t'), 'gyms')));
  await assertFails(getDocs(collection(tester('t', 'neko@primjer.ba'), 'gyms/A/members')));
});

test('vlasnik ukloni člana, pa član opet nema teretanu', async () => {
  const run = (as) => {
    const d = db(as);
    const b = writeBatch(d);
    b.delete(doc(d, 'gyms/A/members/maja'));
    b.update(doc(d, 'gyms/A/state/counters'), { members: 0, last: 'maja' });
    b.update(doc(d, 'users/maja'), { homeGymId: null });
    return b.commit();
  };
  await assertFails(run('workA'));
  await assertFails(run('ownerB'));
  await assertSucceeds(run('ownerA'));
});

test('bez prijave se ne vidi ništa', async () => {
  const d = env.unauthenticatedContext().firestore();
  for (const p of ['gyms/A', 'users/maja', 'packages/basic', 'emailIndex/novi@primjer.ba']) await assertFails(getDoc(doc(d, p)));
});
