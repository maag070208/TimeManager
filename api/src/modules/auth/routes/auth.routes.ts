import { Router } from "express";
import { authenticate } from "@core/middlewares/auth.middleware";
import { totpRateLimiter } from "@core/middlewares/production.middleware";
import { asyncHandler } from "@core/utils/asyncHandler";
import { registerPath } from "@core/swagger/registry";
import {
  LoginInputSchema,
  LoginResultSchema,
  LoginResponseSchema,
  AuthMeSchema,
  RefreshInputSchema,
  RefreshResponseSchema,
  ChangePasswordInputSchema,
  TotpEnrollInputSchema,
  TotpEnrollResponseSchema,
  TotpConfirmInputSchema,
  TotpConfirmedLoginSchema,
  TotpVerifyInputSchema,
  TotpPasswordCodeInputSchema,
  TotpBackupCodesResponseSchema,
} from "../models/dto/auth.dto";
import type { AuthController } from "../controllers/auth.controller";

export const createAuthRouter = (controller: AuthController): Router => {
  const router = Router();

  registerPath({
    method: "post",
    path: "/auth/login",
    tags: ["Auth"],
    summary: "Sign in",
    description:
      "Validates credentials and returns a JWT token. Platform ADMIN/SUPPORT accounts with two-step verification (TOTP) enabled get a challenge (enroll/verify) instead of tokens.",
    request: {
      body: {
        required: true,
        content: { "application/json": { schema: LoginInputSchema } },
      },
    },
    responses: {
      200: {
        description: "Token and user data, or the TOTP challenge for platform accounts",
        content: { "application/json": { schema: LoginResultSchema } },
      },
      400: { description: "Invalid data (ValidationError)" },
      401: { description: "Invalid credentials" },
    },
  });

  registerPath({
    method: "get",
    path: "/auth/me",
    tags: ["Auth"],
    summary: "Current session",
    description:
      "Returns the data of the user authenticated by the token, including their digital badge data (number, job title, department and photo) and whether two-step verification is enabled.",
    security: [{ bearerAuth: [] }],
    responses: {
      200: {
        description: "Authenticated user",
        content: { "application/json": { schema: AuthMeSchema } },
      },
      401: { description: "Missing or invalid token, or inactive user" },
      403: { description: "Platform account that must finish two-step verification (TOTP_REQUIRED)" },
      404: { description: "User not found" },
    },
  });

  registerPath({
    method: "post",
    path: "/auth/refresh",
    tags: ["Auth"],
    summary: "Refresh access token",
    description: "Exchanges a valid refresh token for a new access token and a rotated refresh token.",
    request: {
      body: { required: true, content: { "application/json": { schema: RefreshInputSchema } } },
    },
    responses: {
      200: { description: "New tokens", content: { "application/json": { schema: RefreshResponseSchema } } },
      401: { description: "Invalid or expired refresh token" },
    },
  });

  registerPath({
    method: "post",
    path: "/auth/change-password",
    tags: ["Auth"],
    summary: "Change own password",
    description:
      "Changes the password of the authenticated user. Required when the account has a provisional password (mustChangePassword).",
    security: [{ bearerAuth: [] }],
    request: {
      body: { required: true, content: { "application/json": { schema: ChangePasswordInputSchema } } },
    },
    responses: {
      204: { description: "Password changed" },
      400: { description: "Invalid current password, same password, or invalid body" },
      401: { description: "Missing or invalid token" },
    },
  });

  registerPath({
    method: "post",
    path: "/auth/totp/enroll",
    tags: ["Auth"],
    summary: "Enroll the platform two-step verification",
    description:
      "Creates (or returns) the TOTP secret for a platform account and the otpauth:// URI to render as a QR. Requires the short-lived enrollmentToken returned by the login.",
    request: {
      body: { required: true, content: { "application/json": { schema: TotpEnrollInputSchema } } },
    },
    responses: {
      200: { description: "Secret and otpauth URI", content: { "application/json": { schema: TotpEnrollResponseSchema } } },
      401: { description: "Invalid or expired enrollment token (TOTP_TOKEN_INVALID)" },
      409: { description: "Two-step verification already enabled (TOTP_ALREADY_ENABLED)" },
    },
  });

  registerPath({
    method: "post",
    path: "/auth/totp/enroll/confirm",
    tags: ["Auth"],
    summary: "Confirm the two-step verification enrollment",
    description:
      "Validates the first TOTP code, enables two-step verification and returns the session plus the one-time backup codes. Rate limited per IP.",
    request: {
      body: { required: true, content: { "application/json": { schema: TotpConfirmInputSchema } } },
    },
    responses: {
      200: { description: "Session and backup codes", content: { "application/json": { schema: TotpConfirmedLoginSchema } } },
      401: { description: "Invalid code or token (TOTP_CODE_INVALID / TOTP_TOKEN_INVALID)" },
      409: { description: "Already enabled (TOTP_ALREADY_ENABLED)" },
      429: { description: "Too many attempts" },
    },
  });

  registerPath({
    method: "post",
    path: "/auth/totp/verify",
    tags: ["Auth"],
    summary: "Complete the platform login with a TOTP or backup code",
    description:
      "Exchanges the short-lived challengeToken plus a 6-digit TOTP code or a one-use backup code for a full session. Rate limited per IP.",
    request: {
      body: { required: true, content: { "application/json": { schema: TotpVerifyInputSchema } } },
    },
    responses: {
      200: { description: "Session", content: { "application/json": { schema: LoginResponseSchema } } },
      401: { description: "Invalid code or token (TOTP_CODE_INVALID / TOTP_TOKEN_INVALID)" },
      409: { description: "Two-step verification not enabled (TOTP_NOT_ENABLED)" },
      429: { description: "Too many attempts" },
    },
  });

  registerPath({
    method: "post",
    path: "/auth/totp/disable",
    tags: ["Auth"],
    summary: "Disable own two-step verification",
    description: "Requires the session, the current password and a valid TOTP or backup code.",
    security: [{ bearerAuth: [] }],
    request: {
      body: { required: true, content: { "application/json": { schema: TotpPasswordCodeInputSchema } } },
    },
    responses: {
      204: { description: "Two-step verification disabled" },
      400: { description: "Invalid password (INVALID_PASSWORD)" },
      401: { description: "Missing or invalid token/code" },
      409: { description: "Two-step verification not enabled (TOTP_NOT_ENABLED)" },
    },
  });

  registerPath({
    method: "post",
    path: "/auth/totp/backup-codes",
    tags: ["Auth"],
    summary: "Rotate own backup codes",
    description:
      "Requires the session, the current password and a valid TOTP or backup code; returns the new one-time backup codes.",
    security: [{ bearerAuth: [] }],
    request: {
      body: { required: true, content: { "application/json": { schema: TotpPasswordCodeInputSchema } } },
    },
    responses: {
      200: { description: "New backup codes", content: { "application/json": { schema: TotpBackupCodesResponseSchema } } },
      400: { description: "Invalid password (INVALID_PASSWORD)" },
      401: { description: "Missing or invalid token/code" },
      409: { description: "Two-step verification not enabled (TOTP_NOT_ENABLED)" },
    },
  });

  router.get("/branding", asyncHandler(controller.branding));
  router.post("/login", asyncHandler(controller.login));
  router.post("/refresh", asyncHandler(controller.refresh));
  router.get("/me", authenticate, asyncHandler(controller.me));
  router.post("/change-password", authenticate, asyncHandler(controller.changePassword));
  // 2FA de plataforma: enroll/confirm/verify son públicos (token de propósito
  // `totp` como credencial); disable y backup-codes piden la sesión.
  router.post("/totp/enroll", asyncHandler(controller.totpEnroll));
  router.post("/totp/enroll/confirm", totpRateLimiter, asyncHandler(controller.totpConfirm));
  router.post("/totp/verify", totpRateLimiter, asyncHandler(controller.totpVerify));
  router.post("/totp/disable", authenticate, asyncHandler(controller.totpDisable));
  router.post("/totp/backup-codes", authenticate, asyncHandler(controller.totpBackupCodes));

  return router;
};
