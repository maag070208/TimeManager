package com.axzydev.checklab.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.core.AppVariant
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.Icon
import com.axzydev.checklab.design.Lucide
import com.axzydev.checklab.design.LucideIcon
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.blobatar.hexColor
import com.axzydev.checklab.resources.Res
import com.axzydev.checklab.resources.logo_dark_bg
import io.github.alexzhirkevich.qrose.options.QrBrush
import io.github.alexzhirkevich.qrose.options.solid
import io.github.alexzhirkevich.qrose.rememberQrCodePainter
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel

/** Paleta del login web (`features/auth/login/ui/login.css`). */
private object LoginColors {
    val NavyDeep = Color(0xFF121822)
    val Heading = Brand.Navy
    val Muted = Color(0xFF5B6474)
    val BadgeBg = Color(0xFFEAF6EF)
    val FieldBg = Color(0xFFF1F4F9)
    val FieldFocus = Color(0xFF8C95A3)
    val Label = Color(0xFF2B3442)
    val Placeholder = Color(0xFF8A94A6)
    val TenantChipBg = Color(0xFFECFDF5)
    val TenantChipText = Color(0xFF047857)
    val CardBorder = Color(0xFFE2E8F0)
    val CardBg = Color(0xFFF8FAFC)
    val OnBrand = Brand.Paper
    val OnBrandMuted = Brand.Paper.copy(alpha = 0.7f)
}

private fun initials(name: String) =
    name.split(Regex("\\s+")).filter { it.isNotEmpty() }.takeLast(2).joinToString("") { it.first().uppercase() }

private fun shortTenant(name: String) = name.replace(Regex("^Cliente\\s+(E2E\\s+)?", RegexOption.IGNORE_CASE), "")

/** Panel navy con halo ámbar y anillos: solo la marca de la empresa (o de CheckLab). */
@Composable
private fun BrandHero(companyName: String?) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.linearGradient(listOf(Brand.Navy, LoginColors.NavyDeep), start = Offset.Zero, end = Offset(600f, 1400f)))
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(Brand.Amber.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 1.08f, -size.height * 0.08f),
                        radius = size.width * 0.75f,
                    ),
                )
                val ring = Offset(size.width + 40.dp.toPx(), size.height + 40.dp.toPx())
                drawCircle(Brand.Paper.copy(alpha = 0.06f), radius = 208.dp.toPx(), center = ring, style = Stroke(2.dp.toPx()))
                drawCircle(Brand.Amber.copy(alpha = 0.18f), radius = 144.dp.toPx(), center = ring, style = Stroke(2.dp.toPx()))
            }
            .statusBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 60.dp),
    ) {
        Column {
            if (companyName != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(initials(companyName), color = Brand.Navy, fontWeight = FontWeight.Black, fontSize = 16.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(companyName, color = LoginColors.OnBrand, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("con CheckLab", color = LoginColors.OnBrandMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            } else {
                Image(painterResource(Res.drawable.logo_dark_bg), contentDescription = "Logotipo de CheckLab", modifier = Modifier.height(46.dp))
            }
        }
    }
}

/** Hoja blanca que se monta sobre el panel de marca, como la tarjeta del login web. */
@Composable
fun LoginScaffold(companyName: String?, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current)
    // Con el teclado abierto, el formulario sube al final para que el campo, el
    // aviso de error y el botón no queden debajo del teclado.
    LaunchedEffect(keyboard > 0) {
        if (keyboard > 0) {
            delay(80)
            scroll.animateScrollTo(scroll.maxValue)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.White)) {
        val minSheet = maxHeight * 0.5f
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .imePadding(),
        ) {
            BrandHero(companyName)
            Column(
                Modifier
                    .offset(y = (-28).dp)
                    .fillMaxWidth()
                    .heightIn(min = minSheet)
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(Color.White)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), content = content)
            }
        }
    }
}

@Composable
private fun Badge(text: String) {
    Text(
        text.uppercase(),
        modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(LoginColors.BadgeBg).padding(horizontal = 12.dp, vertical = 5.dp),
        color = Brand.MintInk,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.5.sp,
    )
}

@Composable
private fun Heading(title: String, subtitle: String) {
    Spacer(Modifier.height(18.dp))
    Text(
        title,
        color = LoginColors.Heading,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.6).sp,
        modifier = Modifier.semantics { heading() },
    )
    Spacer(Modifier.height(8.dp))
    Text(subtitle, color = LoginColors.Muted, fontSize = 14.sp, lineHeight = 21.sp)
}

/** Campo píldora del kit web: etiqueta arriba, fondo gris claro, icono a la derecha. */
@Composable
private fun PillField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    icon: LucideIcon,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
    password: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    Text(label, color = LoginColors.Label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(LoginColors.FieldBg)
            .border(2.dp, if (focused) LoginColors.FieldFocus else Color.Transparent, RoundedCornerShape(999.dp))
            .padding(start = 18.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
            if (value.isEmpty()) Text(placeholder, color = LoginColors.Placeholder, fontSize = 16.sp)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = Brand.Ink, fontSize = 16.sp),
                cursorBrush = SolidColor(Brand.MintInk),
                visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (password) KeyboardType.Password else keyboardType,
                    imeAction = imeAction,
                    autoCorrectEnabled = false,
                ),
                keyboardActions = KeyboardActions(
                    onDone = { onDone() },
                    onGo = { onDone() },
                    onSend = { onDone() },
                    onSearch = { onDone() },
                ),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
            )
        }
        val trailing = if (password) (if (visible) Lucide.EyeOff else Lucide.Eye) else icon
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .then(
                    if (password) Modifier.clickable(role = Role.Button) { visible = !visible } else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                trailing,
                LoginColors.Placeholder,
                size = 18.dp,
                description = if (password) (if (visible) "Ocultar contraseña" else "Mostrar contraseña") else null,
            )
        }
    }
    Spacer(Modifier.height(18.dp))
}

@Composable
private fun SubmitButton(text: String, icon: LucideIcon, busy: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (busy) Brand.Navy.copy(alpha = 0.85f) else Brand.Navy)
            .clickable(enabled = !busy, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), color = Brand.Paper, strokeWidth = 2.dp)
        } else {
            Icon(icon, Brand.Paper, size = 18.dp)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, color = Brand.Paper, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TextLink(text: String, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 14.dp),
        color = LoginColors.Muted,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

@Composable
private fun Footer(platform: Boolean = false) {
    Spacer(Modifier.height(28.dp))
    Row(Modifier.fillMaxWidth()) {
        Text(
            if (platform) "CheckLab Admin · Consola del equipo" else "CheckLab · Control de asistencia",
            color = LoginColors.Muted,
            fontSize = 12.5.sp,
            modifier = Modifier.weight(1f),
        )
        Text("v${com.axzydev.checklab.AppVersion.VERSION}", color = LoginColors.Muted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun LoginScreen(notice: String?, viewModel: LoginViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsState()
    val platform = state.variant == AppVariant.PLATFORM
    LoginScaffold(companyName = if (platform) null else state.companyName) {
        Badge(if (platform) "Equipo CheckLab" else "Acceso seguro")
        // La app interna no tiene paso de empresa: entra sin cliente y solo se detiene por el 2FA.
        val step = if (platform && state.step == LoginStep.Company) LoginStep.Credentials else state.step
        when (step) {
            LoginStep.Company -> {
                Heading("Bienvenido de nuevo", "Entra para checar y ver tu jornada.")
                Spacer(Modifier.height(22.dp))
                if (notice != null) {
                    Notice(notice, error = false)
                    Spacer(Modifier.height(14.dp))
                }
                PillField(
                    label = "Código de tu empresa",
                    value = state.company,
                    onChange = viewModel::onCompany,
                    placeholder = "ej. acme",
                    icon = Lucide.Building,
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                    onDone = viewModel::continueWithCompany,
                )
                state.error?.let {
                    Notice(it)
                    Spacer(Modifier.height(14.dp))
                }
                SubmitButton("Continuar", Lucide.ArrowRight, state.busy, viewModel::continueWithCompany)
                Spacer(Modifier.height(14.dp))
                Text(
                    "¿No sabes tu código? Pídelo a Recursos Humanos de tu empresa.",
                    color = LoginColors.Muted,
                    fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }

            LoginStep.Credentials -> {
                if (platform) {
                    Heading("Consola del equipo", "Entra con tu cuenta de CheckLab para administrar a los clientes.")
                } else {
                    Heading("Bienvenido de nuevo", "Entra para checar y ver tu jornada.")
                }
                Spacer(Modifier.height(if (platform) 4.dp else 16.dp))
                // La empresa recordada, con el cambio a la mano (la app interna no tiene empresa).
                if (!platform) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(LoginColors.TenantChipBg)
                            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Lucide.Building, LoginColors.TenantChipText, size = 18.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Empresa", color = LoginColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Text(state.companyName.orEmpty(), color = LoginColors.TenantChipText, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            "Cambiar",
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White)
                                .clickable(role = Role.Button, onClickLabel = "Cambiar de empresa", onClick = viewModel::back)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            color = LoginColors.TenantChipText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.height(22.dp))
                }
                if (notice != null) {
                    Notice(notice, error = false)
                    Spacer(Modifier.height(14.dp))
                }
                PillField(
                    label = if (platform) "Usuario" else "Usuario o número de empleado",
                    value = state.username,
                    onChange = viewModel::onUsername,
                    placeholder = "admin",
                    icon = Lucide.User,
                    keyboardType = KeyboardType.Email,
                )
                PillField(
                    label = "Contraseña",
                    value = state.password,
                    onChange = viewModel::onPassword,
                    placeholder = "••••••••",
                    icon = Lucide.Eye,
                    imeAction = ImeAction.Done,
                    onDone = viewModel::submit,
                    password = true,
                )
                state.error?.let {
                    Notice(it)
                    Spacer(Modifier.height(14.dp))
                }
                val name = if (platform) null else state.companyName
                SubmitButton(
                    when {
                        state.busy -> "Entrando…"
                        name != null -> "Entrar a ${shortTenant(name)}"
                        else -> "Entrar"
                    },
                    Lucide.LogIn,
                    state.busy,
                    viewModel::submit,
                )
            }

            LoginStep.TotpEnroll -> TotpEnrollStep(state, viewModel)
            LoginStep.TotpBackupCodes -> TotpBackupCodesStep(state, viewModel)
            LoginStep.TotpVerify -> TotpVerifyStep(state, viewModel)
        }
        Footer(platform)
    }
}

/** QR del `otpauthUri` con la misma librería de la credencial de Mi perfil. */
@Composable
private fun TotpQr(uri: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .border(1.dp, LoginColors.CardBorder, RoundedCornerShape(20.dp))
            .padding(14.dp),
    ) {
        Image(
            rememberQrCodePainter(uri) { colors { dark = QrBrush.solid(Brand.Navy) } },
            contentDescription = "Código QR para tu app de verificación",
            modifier = Modifier.size(190.dp),
        )
    }
}

@Composable
private fun BackupCodeList(codes: List<String>) {
    SelectionContainer {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            codes.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { code ->
                        Text(
                            code,
                            modifier = Modifier.weight(1f),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Brand.Ink,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/** Alta del segundo factor: QR, clave manual y el primer código de la app. */
@Composable
private fun TotpEnrollStep(state: LoginState, viewModel: LoginViewModel) {
    Badge("Segundo factor")
    Heading(
        "Activa la verificación en dos pasos",
        "Escanea el código con Google Authenticator, 1Password o Authy y escribe el de 6 dígitos para confirmar.",
    )
    Spacer(Modifier.height(18.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val uri = state.totpUri
        if (uri != null) TotpQr(uri)
    }
    Spacer(Modifier.height(16.dp))
    Text("Si no puedes escanearlo, escribe esta clave en tu app:", color = LoginColors.Muted, fontSize = 13.sp)
    Spacer(Modifier.height(6.dp))
    SelectionContainer {
        Text(
            state.totpSecret.orEmpty(),
            fontFamily = FontFamily.Monospace,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = Brand.Ink,
        )
    }
    Spacer(Modifier.height(18.dp))
    PillField(
        label = "Código de 6 dígitos",
        value = state.totpCode,
        onChange = viewModel::onTotpCode,
        placeholder = "123456",
        icon = Lucide.ShieldCheck,
        keyboardType = KeyboardType.Number,
        imeAction = ImeAction.Done,
        onDone = viewModel::confirmEnrollment,
    )
    state.error?.let {
        Notice(it)
        Spacer(Modifier.height(14.dp))
    }
    SubmitButton(if (state.busy) "Verificando…" else "Activar y continuar", Lucide.ShieldCheck, state.busy, viewModel::confirmEnrollment)
    TextLink("Cancelar y volver", viewModel::cancelTotp)
}

/** Los 8 códigos de respaldo se muestran una sola vez, antes de abrir la sesión. */
@Composable
private fun TotpBackupCodesStep(state: LoginState, viewModel: LoginViewModel) {
    Badge("Códigos de respaldo")
    Heading("Guarda tus códigos de respaldo", "Cada código sirve una sola vez si pierdes el teléfono. No volverás a verlos.")
    Spacer(Modifier.height(16.dp))
    Notice("Escríbelos en un lugar seguro o guárdalos en tu gestor de contraseñas antes de continuar.", error = false)
    Spacer(Modifier.height(16.dp))
    val codes = state.backupCodes.orEmpty()
    BackupCodeList(codes)
    Spacer(Modifier.height(20.dp))
    state.error?.let {
        Notice(it)
        Spacer(Modifier.height(14.dp))
    }
    SubmitButton(if (state.busy) "Entrando…" else "Ya los guardé", Lucide.ArrowRight, state.busy, viewModel::acknowledgeBackupCodes)
}

/** Verificación al entrar, con código de la app o de respaldo. */
@Composable
private fun TotpVerifyStep(state: LoginState, viewModel: LoginViewModel) {
    Badge("Verificación en dos pasos")
    Heading(
        "Confirma que eres tú",
        if (state.useBackupCode) "Escribe uno de tus códigos de respaldo." else "Escribe el código de 6 dígitos de tu app.",
    )
    Spacer(Modifier.height(22.dp))
    PillField(
        label = if (state.useBackupCode) "Código de respaldo" else "Código de 6 dígitos",
        value = state.totpCode,
        onChange = viewModel::onTotpCode,
        placeholder = if (state.useBackupCode) "abcd-efgh" else "123456",
        icon = Lucide.ShieldCheck,
        keyboardType = if (state.useBackupCode) KeyboardType.Text else KeyboardType.Number,
        imeAction = ImeAction.Done,
        onDone = viewModel::verifyTotp,
    )
    state.error?.let {
        Notice(it)
        Spacer(Modifier.height(14.dp))
    }
    SubmitButton(if (state.busy) "Verificando…" else "Entrar", Lucide.LogIn, state.busy, viewModel::verifyTotp)
    TextLink(if (state.useBackupCode) "Usar el código de la app" else "Usar un código de respaldo", viewModel::toggleBackupCode)
    TextLink("Volver a iniciar sesión", viewModel::cancelTotp)
}

@Composable
fun ChangePasswordScreen(viewModel: ChangePasswordViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsState()
    LoginScaffold(companyName = null) {
        Badge("Contraseña provisional")
        Heading("Cambia tu contraseña", "Tu cuenta tiene una contraseña provisional. Elige una nueva para continuar.")
        Spacer(Modifier.height(22.dp))
        PillField("Contraseña actual", state.current, viewModel::onCurrent, "••••••••", Lucide.KeyRound, password = true)
        PillField("Nueva contraseña", state.next, viewModel::onNext, "Mínimo 6 caracteres", Lucide.KeyRound, password = true)
        PillField(
            "Confirma la nueva contraseña",
            state.confirm,
            viewModel::onConfirm,
            "••••••••",
            Lucide.KeyRound,
            imeAction = ImeAction.Done,
            onDone = viewModel::submit,
            password = true,
        )
        state.error?.let {
            Notice(it)
            Spacer(Modifier.height(14.dp))
        }
        SubmitButton(if (state.busy) "Guardando…" else "Guardar y entrar", Lucide.ShieldCheck, state.busy, viewModel::submit)
        Spacer(Modifier.height(6.dp))
        TextLink("Salir", viewModel::signOut)
        Footer()
    }
}
