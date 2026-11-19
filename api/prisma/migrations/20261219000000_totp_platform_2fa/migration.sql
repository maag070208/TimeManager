-- Verificación en dos pasos (TOTP) del equipo de plataforma (ADMIN/SUPPORT).
-- El secreto se guarda cifrado (`core/utils/crypto`); los códigos de respaldo
-- van hasheados con sha256 en un arreglo JSON. Las cuentas de cliente quedan
-- con las tres columnas en NULL.
ALTER TABLE "users"
  ADD COLUMN "totpSecret" TEXT,
  ADD COLUMN "totpEnabledAt" TIMESTAMP(3),
  ADD COLUMN "totpBackupCodes" JSONB;
