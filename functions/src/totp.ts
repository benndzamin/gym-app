import { createHmac, timingSafeEqual } from "node:crypto";

/**
 * Rotirajući kod za ulaz (TOTP, RFC 6238 uz HMAC-SHA256).
 * Ista logika postoji u aplikaciji: core/data/.../qr/Totp.kt. Ako se mijenja ovdje, mijenja se i tamo.
 */
export const STEP_SECONDS = 30;
export const DIGITS = 8;
export const QR_PREFIX = "GYM1";

export function stepFor(epochMillis: number): number {
  return Math.floor(epochMillis / 1000 / STEP_SECONDS);
}

export function codeFor(secret: Buffer, step: number): string {
  const counter = Buffer.alloc(8);
  counter.writeBigUInt64BE(BigInt(step));
  const hmac = createHmac("sha256", secret).update(counter).digest();
  const offset = hmac[hmac.length - 1] & 0x0f;
  const binary =
    ((hmac[offset] & 0x7f) << 24) |
    ((hmac[offset + 1] & 0xff) << 16) |
    ((hmac[offset + 2] & 0xff) << 8) |
    (hmac[offset + 3] & 0xff);
  return (binary % 10 ** DIGITS).toString().padStart(DIGITS, "0");
}

/**
 * Vraća korak koji odgovara kodu (uz toleranciju ±window koraka), ili null.
 */
export function matchStep(secret: Buffer, code: string, atMillis: number, window = 1): number | null {
  const center = stepFor(atMillis);
  const given = Buffer.from(code);
  for (let d = -window; d <= window; d++) {
    const step = center + d;
    const expected = Buffer.from(codeFor(secret, step));
    if (expected.length === given.length && timingSafeEqual(expected, given)) return step;
  }
  return null;
}

export interface QrPayload {
  uid: string;
  code: string;
}

export function parsePayload(raw: string): QrPayload | null {
  const parts = raw.trim().split(".");
  if (parts.length !== 3 || parts[0] !== QR_PREFIX) return null;
  const [, uid, code] = parts;
  if (!/^[A-Za-z0-9]{10,128}$/.test(uid) || !/^\d{8}$/.test(code)) return null;
  return { uid, code };
}
