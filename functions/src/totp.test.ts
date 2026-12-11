import { test } from "node:test";
import assert from "node:assert/strict";
import { codeFor, matchStep, parsePayload, stepFor } from "./totp.js";

// Isti vektor se provjerava u Kotlin testu (TotpTest.kt), da server i telefon računaju isto.
const secret = Buffer.from("12345678901234567890123456789012", "ascii");

test("RFC 6238 SHA256 vektor (8 cifara)", () => {
  assert.equal(codeFor(secret, stepFor(59_000)), "46119246");
  assert.equal(codeFor(secret, stepFor(1_111_111_109_000)), "68084774");
});

test("tolerancija ±1 korak", () => {
  const now = 1_700_000_000_000;
  const code = codeFor(secret, stepFor(now) - 1);
  assert.equal(matchStep(secret, code, now), stepFor(now) - 1);
  const old = codeFor(secret, stepFor(now) - 3);
  assert.equal(matchStep(secret, old, now), null);
});

test("parsiranje QR sadržaja", () => {
  assert.deepEqual(parsePayload("GYM1.abcDEF1234567.12345678"), { uid: "abcDEF1234567", code: "12345678" });
  assert.equal(parsePayload("GYM2.abcDEF1234567.12345678"), null);
  assert.equal(parsePayload("GYM1.abc.1234"), null);
});
