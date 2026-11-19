import { test } from "node:test";
import assert from "node:assert/strict";
import {
  BACKUP_CODE_COUNT,
  base32Decode,
  base32Encode,
  generateBackupCodes,
  generateTotpSecret,
  hashBackupCode,
  hotp,
  matchesBackupCode,
  normalizeBackupCode,
  otpauthUri,
  totpCode,
  verifyTotpCode,
} from "./totp";

/** RFC 6238, apéndice B: secreto ASCII "12345678901234567890". */
const RFC_SECRET = base32Encode(Buffer.from("12345678901234567890", "ascii"));

test("base32 ida y vuelta y secreto nuevo de 32 caracteres", () => {
  assert.equal(RFC_SECRET, "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
  assert.equal(base32Decode(RFC_SECRET).toString("ascii"), "12345678901234567890");
  const secret = generateTotpSecret();
  assert.match(secret, /^[A-Z2-7]{32}$/);
  assert.equal(base32Decode(secret).length, 20);
  assert.throws(() => base32Decode("NO-VALE-1"), /INVALID_BASE32_SECRET/);
});

test("TOTP con los vectores de RFC 6238 (SHA1, 8 dígitos)", () => {
  const vectors: Array<[number, string]> = [
    [59, "94287082"],
    [1111111109, "07081804"],
    [1111111111, "14050471"],
    [1234567890, "89005924"],
    [2000000000, "69279037"],
    [20000000000, "65353130"],
  ];
  for (const [at, expected] of vectors) {
    assert.equal(hotp(RFC_SECRET, Math.floor(at / 30), 8), expected, `T=${at}`);
  }
});

test("el reloj del teléfono puede ir un paso adelantado o atrasado", () => {
  const secret = generateTotpSecret();
  const now = 1_797_000_000_000;
  assert.ok(verifyTotpCode(secret, totpCode(secret, now), now));
  assert.ok(verifyTotpCode(secret, totpCode(secret, now - 30_000), now));
  assert.ok(verifyTotpCode(secret, totpCode(secret, now + 30_000), now));
  assert.equal(verifyTotpCode(secret, totpCode(secret, now - 60_000), now), false);
  assert.equal(verifyTotpCode(secret, totpCode(secret, now + 60_000), now), false);
  assert.equal(verifyTotpCode(secret, "12345", now), false);
  assert.equal(verifyTotpCode(secret, "abcdef", now), false);
  assert.equal(verifyTotpCode(secret, "", now), false);
});

test("la URI otpauth respeta el contrato que lee la app", () => {
  const uri = otpauthUri("ABCDEF234567", "ana.admin");
  assert.equal(
    uri,
    "otpauth://totp/CheckLab:ana.admin?secret=ABCDEF234567&issuer=CheckLab&algorithm=SHA1&digits=6&period=30"
  );
});

test("los códigos de respaldo son 8, único y con formato xxxx-xxxx", () => {
  const codes = generateBackupCodes();
  assert.equal(codes.length, BACKUP_CODE_COUNT);
  assert.equal(new Set(codes).size, BACKUP_CODE_COUNT);
  for (const code of codes) assert.match(code, /^[a-z2-9]{4}-[a-z2-9]{4}$/);
});

test("el código de respaldo se normaliza, se guarda hasheado y se compara sin filtrarlo", () => {
  const [code] = generateBackupCodes(1);
  const hash = hashBackupCode(code);
  assert.match(hash, /^[a-f0-9]{64}$/);
  assert.equal(hash.includes(code), false);
  assert.equal(normalizeBackupCode(` ${code.toUpperCase().replace("-", " - ")} `), normalizeBackupCode(code));
  assert.ok(matchesBackupCode(hash, code));
  assert.ok(matchesBackupCode(hash, code.replace("-", "").toUpperCase()));
  assert.equal(matchesBackupCode(hash, "otro-codigo"), false);
  assert.equal(matchesBackupCode("", code), false);
});
