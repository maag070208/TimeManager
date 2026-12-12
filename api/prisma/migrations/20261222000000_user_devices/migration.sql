-- Teléfono registrado por persona: la app firma cada checada con una llave del
-- chip seguro que exige huella o Face ID. Sin backfill: nadie tiene teléfono aún.
CREATE TYPE "UserDeviceStatus" AS ENUM ('ACTIVE', 'PENDING', 'REVOKED');

CREATE TABLE "user_devices" (
  "id" TEXT NOT NULL,
  "tenantId" TEXT NOT NULL DEFAULT current_setting('app.tenant_id'::text, true),
  "userId" TEXT NOT NULL,
  "hardwareId" TEXT NOT NULL,
  "publicKey" TEXT NOT NULL,
  "platform" TEXT NOT NULL,
  "model" TEXT,
  "biometric" BOOLEAN NOT NULL,
  "status" "UserDeviceStatus" NOT NULL,
  "decidedById" TEXT,
  "decidedAt" TIMESTAMP(3),
  "lastUsedAt" TIMESTAMP(3),
  "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "user_devices_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "user_devices_userId_publicKey_key" ON "user_devices"("userId", "publicKey");
CREATE INDEX "user_devices_tenantId_idx" ON "user_devices"("tenantId");
CREATE INDEX "user_devices_tenantId_hardwareId_idx" ON "user_devices"("tenantId", "hardwareId");
CREATE INDEX "user_devices_userId_status_idx" ON "user_devices"("userId", "status");
-- Un teléfono activo pertenece a una sola persona del cliente, y cada persona tiene un solo teléfono activo.
CREATE UNIQUE INDEX "user_devices_active_hardware_key" ON "user_devices"("tenantId", "hardwareId") WHERE "status" = 'ACTIVE';
CREATE UNIQUE INDEX "user_devices_active_user_key" ON "user_devices"("userId") WHERE "status" = 'ACTIVE';
ALTER TABLE "user_devices" ADD CONSTRAINT "user_devices_userId_fkey"
  FOREIGN KEY ("userId") REFERENCES "users"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "user_devices" ADD CONSTRAINT "user_devices_decidedById_fkey"
  FOREIGN KEY ("decidedById") REFERENCES "users"("id") ON DELETE SET NULL ON UPDATE CASCADE;

ALTER TABLE "user_devices" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "user_devices" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON "user_devices"
  USING ("tenantId" = app_current_tenant_id()) WITH CHECK ("tenantId" = app_current_tenant_id());

ALTER TABLE "users" ADD COLUMN "requireRegisteredDevice" BOOLEAN NOT NULL DEFAULT false;

ALTER TABLE "remote_punches" ADD COLUMN "deviceId" TEXT;
ALTER TABLE "remote_punches" ADD CONSTRAINT "remote_punches_deviceId_fkey"
  FOREIGN KEY ("deviceId") REFERENCES "user_devices"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
CREATE INDEX "remote_punches_deviceId_idx" ON "remote_punches"("deviceId");
