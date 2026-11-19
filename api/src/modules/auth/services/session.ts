import type { User } from "@prisma/client";
import { signToken, signRefreshToken, type JwtPayload } from "@core/utils/security";
import { entityToAuthUserDto, userToEntity } from "../mappers/auth.mapper";
import type { LoginResponse } from "../models/dto/auth.dto";

/**
 * Sesión de un login ya autenticado (contraseña correcta y, si aplica, TOTP
 * verificado): access token, refresh y usuario. Único lugar donde se firman los
 * tokens de una sesión para que login y 2FA queden idénticos.
 */
export const issueSession = (
  user: User & { extraRoles?: Array<{ role: string }> }
): LoginResponse => {
  const entity = userToEntity(user);
  const payload: JwtPayload = {
    id: entity.id,
    username: entity.username,
    role: entity.role,
    roles: [entity.role, ...(user.extraRoles ?? []).map((role) => role.role)],
    departmentId: entity.departmentId,
    tenantId: entity.tenantId,
  };
  return {
    token: signToken(payload),
    refreshToken: signRefreshToken({ id: entity.id, username: entity.username, tenantId: entity.tenantId }),
    user: entityToAuthUserDto(entity),
  };
};
