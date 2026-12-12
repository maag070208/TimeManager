-- Convenio individual: la persona no puede salir a comer (art. 64 LFT) y su comida cuenta como trabajada.
ALTER TABLE "workday_distribution_agreements" ADD COLUMN "mealCountsAsWorked" BOOLEAN NOT NULL DEFAULT false;
