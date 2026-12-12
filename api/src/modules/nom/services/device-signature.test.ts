import { test } from "node:test";
import assert from "node:assert/strict";
import { generateKeyPairSync, sign } from "node:crypto";
import { parseDevicePublicKey, punchSigningPayload, verifyPunchSignature } from "./device-signature";

const pair = () => {
  const { publicKey, privateKey } = generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  return { publicKey: publicKey.export({ format: "der", type: "spki" }).toString("base64"), privateKey };
};

const payload = punchSigningPayload({ userId: "u1", deviceId: "d1", clientEventId: "e1", type: "ENTRY" });

test("acepta la firma del teléfono registrado", () => {
  const { publicKey, privateKey } = pair();
  const signature = sign("sha256", Buffer.from(payload), privateKey).toString("base64");
  assert.equal(verifyPunchSignature(publicKey, payload, signature), true);
});

test("rechaza la firma de otro teléfono", () => {
  const mine = pair();
  const other = pair();
  const signature = sign("sha256", Buffer.from(payload), other.privateKey).toString("base64");
  assert.equal(verifyPunchSignature(mine.publicKey, payload, signature), false);
});

test("una firma no sirve para otra checada ni otra persona", () => {
  const { publicKey, privateKey } = pair();
  const signature = sign("sha256", Buffer.from(payload), privateKey).toString("base64");
  const otherEvent = punchSigningPayload({ userId: "u1", deviceId: "d1", clientEventId: "e2", type: "ENTRY" });
  const otherUser = punchSigningPayload({ userId: "u2", deviceId: "d1", clientEventId: "e1", type: "ENTRY" });
  assert.equal(verifyPunchSignature(publicKey, otherEvent, signature), false);
  assert.equal(verifyPunchSignature(publicKey, otherUser, signature), false);
});

test("solo acepta llaves P-256", () => {
  const rsa = generateKeyPairSync("rsa", { modulusLength: 2048 }).publicKey.export({ format: "der", type: "spki" }).toString("base64");
  assert.equal(parseDevicePublicKey(rsa), null);
  assert.equal(parseDevicePublicKey("no-es-llave"), null);
  assert.notEqual(parseDevicePublicKey(pair().publicKey), null);
});

test("firma basura no truena", () => {
  assert.equal(verifyPunchSignature(pair().publicKey, payload, "@@@"), false);
});
