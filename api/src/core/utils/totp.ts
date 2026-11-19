import { createHash, createHmac, randomBytes, randomInt, timingSafeEqual } from "node:crypto";

/**
 * TOTP (RFC 6238, SHA1, 6 dígitos, pasos de 30 s) y códigos de respaldo de la
 * verificación en dos pasos del equipo de plataforma. Implementado con
 * `node:crypto`: sin dependencias nuevas.
 */

export const TOTP_DIGITS = 6;
export const TOTP_PERIOD_SECONDS = 30;
/** Tolerancia por defecto: ±1 paso (reloj del teléfono adelantado o atrasado). */
export const TOTP_WINDOW = 1;
export const TOTP_ISSUER = "CheckLab";
/** 160 bits, el tamaño recomendado por RFC 4226. */
const TOTP_SECRET_BYTES = 20;
const BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

export const base32Encode = (buffer: Buffer): string => {
  let bits = 0;
  let value = 0;
  let out = "";
  for (const byte of buffer) {
    value = (value << 8) | byte;
    bits += 8;
    while (bits >= 5) {
      out += BASE32_ALPHABET[(value >>> (bits - 5)) & 31];
      bits -= 5;
    }
  }
  if (bits > 0) out += BASE32_ALPHABET[(value << (5 - bits)) & 31];
  return out;
};

export const base32Decode = (secret: string): Buffer => {
  const clean = (secret ?? "").replace(/[\s-]/g, "").toUpperCase().replace(/=+$/, "");
  if (!clean || /[^A-Z2-7]/.test(clean)) throw new Error("INVALID_BASE32_SECRET");
  let bits = 0;
  let value = 0;
  const out: number[] = [];
  for (const char of clean) {
    value = (value << 5) | BASE32_ALPHABET.indexOf(char);
    bits += 5;
    if (bits >= 8) {
      out.push((value >>> (bits - 8)) & 0xff);
      bits -= 8;
    }
  }
  return Buffer.from(out);
};

/** Secreto nuevo en base32 (32 caracteres). */
export const generateTotpSecret = (): string => base32Encode(randomBytes(TOTP_SECRET_BYTES));

/** Código HMAC del contador (`contador` = segundos / 30). */
export const hotp = (secret: string, counter: number, digits = TOTP_DIGITS): string => {
  const buffer = Buffer.alloc(8);
  buffer.writeBigUInt64BE(BigInt(counter));
  const digest = createHmac("sha1", base32Decode(secret)).update(buffer).digest();
  const offset = digest[digest.length - 1] & 0x0f;
  const binary = digest.readUInt32BE(offset) & 0x7fffffff;
  return (binary % 10 ** digits).toString().padStart(digits, "0");
};

export const totpCode = (secret: string, atMs: number = Date.now(), digits = TOTP_DIGITS): string =>
  hotp(secret, Math.floor(atMs / 1000 / TOTP_PERIOD_SECONDS), digits);

/** ¿El código de 6 dígitos corresponde a la ventana de `atMs` (± `window` pasos)? */
export const verifyTotpCode = (
  secret: string,
  code: string,
  atMs: number = Date.now(),
  window: number = TOTP_WINDOW
): boolean => {
  const normalized = (code ?? "").replace(/\s+/g, "");
  if (!new RegExp(`^\\d{${TOTP_DIGITS}}$`).test(normalized)) return false;
  const step = Math.floor(atMs / 1000 / TOTP_PERIOD_SECONDS);
  const candidate = Buffer.from(normalized);
  let match = false;
  for (let offset = -window; offset <= window; offset++) {
    const expected = Buffer.from(hotp(secret, step + offset));
    if (expected.length === candidate.length && timingSafeEqual(expected, candidate)) match = true;
  }
  return match;
};

/** URI que se pinta como QR en la app de autenticación. */
export const otpauthUri = (secret: string, account: string, issuer = TOTP_ISSUER): string =>
  `otpauth://totp/${issuer}:${encodeURIComponent(account)}?secret=${secret}&issuer=${encodeURIComponent(issuer)}` +
  `&algorithm=SHA1&digits=${TOTP_DIGITS}&period=${TOTP_PERIOD_SECONDS}`;

export const BACKUP_CODE_COUNT = 8;
/** Sin caracteres ambiguos (no i, l, o, 0, 1). */
const BACKUP_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";

/** Códigos de respaldo `xxxx-xxxx`, únicos entre sí. */
export const generateBackupCodes = (count = BACKUP_CODE_COUNT): string[] => {
  const codes = new Set<string>();
  while (codes.size < count) {
    let raw = "";
    for (let i = 0; i < 8; i++) raw += BACKUP_ALPHABET[randomInt(BACKUP_ALPHABET.length)];
    codes.add(`${raw.slice(0, 4)}-${raw.slice(4)}`);
  }
  return [...codes];
};

/** Normaliza lo que teclea la persona (mayúsculas, espacios o guiones de más). */
export const normalizeBackupCode = (code: string): string =>
  (code ?? "").trim().toLowerCase().replace(/[\s-]/g, "");

/** En la base se guarda solo el hash sha256, nunca el código. */
export const hashBackupCode = (code: string): string =>
  createHash("sha256").update(normalizeBackupCode(code)).digest("hex");

/** Compara un código contra un hash guardado en tiempo constante. */
export const matchesBackupCode = (storedHash: string, code: string): boolean => {
  const hash = Buffer.from(hashBackupCode(code), "hex");
  const stored = Buffer.from(storedHash, "hex");
  return hash.length > 0 && hash.length === stored.length && timingSafeEqual(hash, stored);
};
