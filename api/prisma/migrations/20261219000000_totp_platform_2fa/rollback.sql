-- Revierte la verificación en dos pasos del equipo de plataforma.
ALTER TABLE "users"
  DROP COLUMN IF EXISTS "totpBackupCodes",
  DROP COLUMN IF EXISTS "totpEnabledAt",
  DROP COLUMN IF EXISTS "totpSecret";
