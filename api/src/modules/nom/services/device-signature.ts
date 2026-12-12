import { createPublicKey, verify, type KeyObject } from "node:crypto";

/**
 * Lo que firma el teléfono en cada checada. Liga la firma a la persona, al
 * teléfono y al `clientEventId` (único), así que una firma no sirve para otra
 * checada ni para otra cuenta.
 */
export const punchSigningPayload = (p: {
  userId: string;
  deviceId: string;
  clientEventId: string;
  type: string;
}): string => ["tm-punch-v1", p.userId, p.deviceId, p.clientEventId, p.type].join("\n");

/** Llave pública P-256 (DER SPKI en base64) o `null` si no lo es. */
export const parseDevicePublicKey = (base64: string): KeyObject | null => {
  try {
    const key = createPublicKey({ key: Buffer.from(base64, "base64"), format: "der", type: "spki" });
    return key.asymmetricKeyType === "ec" && key.asymmetricKeyDetails?.namedCurve === "prime256v1" ? key : null;
  } catch {
    return null;
  }
};

/** ECDSA P-256 / SHA-256 con firma DER (lo que entregan Keystore y Secure Enclave). */
export const verifyPunchSignature = (publicKey: string, payload: string, signatureBase64: string): boolean => {
  const key = parseDevicePublicKey(publicKey);
  if (!key) return false;
  try {
    return verify("sha256", Buffer.from(payload, "utf8"), key, Buffer.from(signatureBase64, "base64"));
  } catch {
    return false;
  }
};
