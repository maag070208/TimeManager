package com.axzydev.checklab.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.auth.SessionRepository
import com.axzydev.checklab.auth.SessionState
import org.koin.compose.koinInject

/** Sesión actual dentro del marco de la app (las consolas solo se montan con sesión). */
@Composable
internal fun currentMe(): Me? {
    val session: SessionRepository = koinInject()
    val state by session.state.collectAsState()
    return (state as? SessionState.SignedIn)?.me
}
