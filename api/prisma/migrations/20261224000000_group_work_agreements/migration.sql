-- Acuerdos de grupo: reglamento interior, contrato colectivo o convenio con el
-- sindicato, ligados a horarios. Sin backfill: no hay acuerdos de grupo aún.
CREATE TYPE "GroupAgreementKind" AS ENUM ('REGLAMENTO_INTERIOR', 'CONTRATO_COLECTIVO', 'CONVENIO_SINDICAL');

CREATE TABLE "group_work_agreements" (
  "id" TEXT NOT NULL,
  "tenantId" TEXT NOT NULL DEFAULT current_setting('app.tenant_id'::text, true),
  "kind" "GroupAgreementKind" NOT NULL,
  "title" TEXT NOT NULL,
  "summary" TEXT NOT NULL,
  "reference" TEXT,
  "distributesHours" BOOLEAN NOT NULL DEFAULT false,
  "mealCountsAsWorked" BOOLEAN NOT NULL DEFAULT false,
  "effectiveFrom" DATE NOT NULL,
  "effectiveTo" DATE,
  "documentKey" TEXT,
  "documentName" TEXT,
  "documentType" TEXT,
  "createdById" TEXT,
  "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "group_work_agreements_pkey" PRIMARY KEY ("id")
);
CREATE INDEX "group_work_agreements_tenantId_effectiveFrom_idx" ON "group_work_agreements"("tenantId", "effectiveFrom");
ALTER TABLE "group_work_agreements" ADD CONSTRAINT "group_work_agreements_createdById_fkey"
  FOREIGN KEY ("createdById") REFERENCES "users"("id") ON DELETE SET NULL ON UPDATE CASCADE;

CREATE TABLE "group_work_agreement_schedules" (
  "tenantId" TEXT NOT NULL DEFAULT current_setting('app.tenant_id'::text, true),
  "agreementId" TEXT NOT NULL,
  "scheduleId" TEXT NOT NULL,
  CONSTRAINT "group_work_agreement_schedules_pkey" PRIMARY KEY ("agreementId", "scheduleId")
);
CREATE INDEX "group_work_agreement_schedules_scheduleId_idx" ON "group_work_agreement_schedules"("scheduleId");
ALTER TABLE "group_work_agreement_schedules" ADD CONSTRAINT "group_work_agreement_schedules_agreementId_fkey"
  FOREIGN KEY ("agreementId") REFERENCES "group_work_agreements"("id") ON DELETE CASCADE ON UPDATE CASCADE;
ALTER TABLE "group_work_agreement_schedules" ADD CONSTRAINT "group_work_agreement_schedules_scheduleId_fkey"
  FOREIGN KEY ("scheduleId") REFERENCES "schedules"("id") ON DELETE CASCADE ON UPDATE CASCADE;

ALTER TABLE "group_work_agreements" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "group_work_agreements" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON "group_work_agreements"
  USING ("tenantId" = app_current_tenant_id()) WITH CHECK ("tenantId" = app_current_tenant_id());
ALTER TABLE "group_work_agreement_schedules" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "group_work_agreement_schedules" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON "group_work_agreement_schedules"
  USING ("tenantId" = app_current_tenant_id()) WITH CHECK ("tenantId" = app_current_tenant_id());
