import { prismaClient } from "@core/config/database";
import { AuthService } from "./services/auth.service";
import { TotpService } from "./services/totp.service";
import { AuthController } from "./controllers/auth.controller";
import { createAuthRouter } from "./routes/auth.routes";

export { AuthService } from "./services/auth.service";
export { TotpService } from "./services/totp.service";
export { AuthController } from "./controllers/auth.controller";
export * as authMappers from "./mappers/auth.mapper";

export const createAuthModule = () => {
  const service = new AuthService(prismaClient);
  const totp = new TotpService(prismaClient);
  const controller = new AuthController(service, totp);
  return createAuthRouter(controller);
};

export default createAuthModule;