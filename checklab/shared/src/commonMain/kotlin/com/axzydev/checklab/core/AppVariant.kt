package com.axzydev.checklab.core

/**
 * Qué app se compiló. Las dos salen del mismo código pero se instalan por
 * separado: la de clientes nunca ofrece el acceso del equipo CheckLab, y la
 * interna nunca deja entrar a una cuenta de cliente.
 */
enum class AppVariant {
    /** CheckLab: personal, RH y administradores de las empresas cliente. */
    CLIENT,

    /** CheckLab Admin: el equipo de CheckLab (ADMIN/SUPPORT, sin empresa). */
    PLATFORM;

    companion object {
        /** Valor de build (`BuildConfig`/`Info.plist`); cualquier otra cosa es la app de clientes. */
        fun of(raw: String?): AppVariant = if (raw?.trim()?.lowercase() == "platform") PLATFORM else CLIENT
    }
}
