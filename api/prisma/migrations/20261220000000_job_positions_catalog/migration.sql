-- Un solo concepto de puesto: el catálogo `payroll_positions`. El salario pasa
-- a ser opcional, desaparece el «cargo» del puesto y el puesto que cada persona
-- traía como texto libre (`users.jobTitle`) se vuelve un puesto del catálogo
-- que hereda el salario del puesto de nómina que ya tenía la persona.

ALTER TABLE "payroll_positions" ALTER COLUMN "dailySalary" DROP NOT NULL;

INSERT INTO "payroll_positions" ("id", "tenantId", "name", "dailySalary", "sbcDaily", "active", "createdAt", "updatedAt")
SELECT gen_random_uuid()::text, t."tenantId", t."name", t."dailySalary", t."sbcDaily", true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM (
  SELECT DISTINCT ON (u."tenantId", lower(btrim(u."jobTitle")))
    u."tenantId", btrim(u."jobTitle") AS "name", p."dailySalary", p."sbcDaily"
  FROM "users" u
  LEFT JOIN "payroll_positions" p ON p."id" = u."payrollPositionId"
  WHERE u."tenantId" IS NOT NULL
    AND btrim(coalesce(u."jobTitle", '')) <> ''
  ORDER BY u."tenantId", lower(btrim(u."jobTitle")), (p."dailySalary" IS NULL), u."createdAt"
) t
WHERE NOT EXISTS (
  SELECT 1 FROM "payroll_positions" e
  WHERE e."tenantId" = t."tenantId" AND lower(e."name") = lower(t."name")
);

UPDATE "payroll_positions" p SET "active" = true, "updatedAt" = CURRENT_TIMESTAMP
WHERE p."active" = false AND EXISTS (
  SELECT 1 FROM "users" u
  WHERE u."tenantId" = p."tenantId" AND lower(btrim(coalesce(u."jobTitle", ''))) = lower(p."name")
);

UPDATE "users" u SET "payrollPositionId" = p."id"
FROM "payroll_positions" p
WHERE p."tenantId" = u."tenantId"
  AND lower(p."name") = lower(btrim(coalesce(u."jobTitle", '')))
  AND u."payrollPositionId" IS DISTINCT FROM p."id";

UPDATE "users" u SET "jobTitle" = p."name"
FROM "payroll_positions" p
WHERE u."payrollPositionId" = p."id" AND u."jobTitle" IS DISTINCT FROM p."name";

UPDATE "users" SET "jobTitle" = NULL
WHERE "payrollPositionId" IS NULL AND "jobTitle" IS NOT NULL;

-- La columna "payroll_positions"."jobTitle" queda sin uso (fuera del schema) para
-- que el API anterior siga leyendo mientras se publica el nuevo.
