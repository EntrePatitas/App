package cl.entrepatitas.app.ui.pantallas.auth

import androidx.compose.material3.TextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.entrepatitas.app.R
import cl.entrepatitas.app.domain.modelo.Cuenta
import cl.entrepatitas.app.domain.util.FormatoFecha
import cl.entrepatitas.app.ui.componentes.BarraSuperior
import cl.entrepatitas.app.ui.componentes.BotonContorno
import cl.entrepatitas.app.ui.componentes.BotonPrincipal
import cl.entrepatitas.app.ui.componentes.BotonTexto
import cl.entrepatitas.app.ui.componentes.Icono
import cl.entrepatitas.app.ui.componentes.SimboloUmbral
import cl.entrepatitas.app.ui.componentes.TarjetaAviso
import cl.entrepatitas.app.ui.theme.AmarilloAfiche
import cl.entrepatitas.app.ui.theme.Tinta
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

private val TextoAfiche = Color(0xFF1D1A08)

@Composable
private fun coloresCampoAfiche() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
    errorContainerColor = Color.White,
    focusedBorderColor = Tinta,
    unfocusedBorderColor = Tinta.copy(alpha = 0.7f),
    focusedLabelColor = Tinta,
    unfocusedLabelColor = Tinta,
    focusedTextColor = Color(0xFF161A33),
    unfocusedTextColor = Color(0xFF161A33),
    cursorColor = Tinta,
    focusedTrailingIconColor = Tinta,
    unfocusedTrailingIconColor = Tinta,
)

/** Botón «Continuar con Google»: intenta el selector nativo y, si no está, usa el navegador. */
@Composable
private fun BotonGoogle(vm: AuthViewModel, cargando: Boolean) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    val estado by vm.estado.collectAsStateWithLifecycle()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
    OutlinedButton(
        onClick = {
            vm.empezarGoogle()
            alcance.launch {
                when (val r = InicioGoogle.solicitar(contexto)) {
                    is ResultadoGoogle.Token -> vm.conGoogle(r.idToken, r.nonce)
                    ResultadoGoogle.Cancelado -> vm.cancelarGoogle()
                    ResultadoGoogle.UsarNavegador -> vm.conGoogleEnNavegador()
                }
            }
        },
        enabled = !cargando,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = CircleShape,
        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = Color(0xFF161A33)),
        border = androidx.compose.foundation.BorderStroke(1.dp, Tinta.copy(alpha = 0.7f)),
    ) {
        if (cargando) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Tinta)
        else androidx.compose.foundation.Image(painterResource(R.drawable.ic_google), null, Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text("Continuar con Google", style = MaterialTheme.typography.labelLarge)
    }
    if (estado.ofrecerNavegador && !cargando) {
        TextButton(onClick = { vm.conGoogleEnNavegador() }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("¿No pudiste entrar? Continuar con Google en el navegador", color = Tinta,
                style = MaterialTheme.typography.labelLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
    }
}

@Composable
private fun CampoClave(valor: String, alCambiar: (String) -> Unit, etiqueta: String, accion: ImeAction, alEnviar: () -> Unit) {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = valor,
        onValueChange = alCambiar,
        label = { Text(etiqueta) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = accion),
        keyboardActions = KeyboardActions(onDone = { alEnviar() }),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icono(if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                    if (visible) "Ocultar contraseña" else "Mostrar contraseña")
            }
        },
        colors = coloresCampoAfiche(),
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun MensajeError(error: String?) {
    if (error == null) return
    Surface12(error)
}

@Composable
private fun Surface12(texto: String) {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFFF9DEDC), RoundedCornerShape(12.dp)).padding(12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icono(R.drawable.ic_warning, null, tinte = Color(0xFF8C1D18), tamano = 20.dp)
        Text(texto, style = MaterialTheme.typography.bodyMedium, color = Color(0xFF410E0B))
    }
}

/** 01 · Inicio de sesión (fondo amarillo afiche, símbolo «Umbral»). */
@Composable
fun LoginPantalla(alCrearCuenta: () -> Unit, vm: AuthViewModel = koinViewModel()) {
    val estado by vm.estado.collectAsStateWithLifecycle()
    var correo by rememberSaveable { mutableStateOf("") }
    var clave by rememberSaveable { mutableStateOf("") }
    val foco = LocalFocusManager.current

    Column(
        Modifier.fillMaxSize().background(AmarilloAfiche).statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(56.dp))
        SimboloUmbral(Modifier.size(64.dp).semantics { contentDescription = "EntrePatitas" })
        Spacer(Modifier.height(40.dp))
        Text("Alguien de tu barrio puede haberla visto", style = MaterialTheme.typography.headlineSmall,
            color = TextoAfiche, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = correo, onValueChange = { correo = it; vm.limpiarError() },
            label = { Text("Correo") }, placeholder = { Text("nombre@correo.cl") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            colors = coloresCampoAfiche(), shape = RoundedCornerShape(4.dp), modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        CampoClave(clave, { clave = it; vm.limpiarError() }, "Contraseña", ImeAction.Done) {
            foco.clearFocus(); vm.iniciarSesion(correo, clave)
        }
        Spacer(Modifier.height(16.dp))
        MensajeError(estado.error)
        if (estado.error != null) Spacer(Modifier.height(12.dp))
        BotonPrincipal(
            "Iniciar sesión", { foco.clearFocus(); vm.iniciarSesion(correo, clave) },
            Modifier.fillMaxWidth(), cargando = estado.cargando, habilitado = !estado.cargandoGoogle,
            colores = ButtonDefaults.buttonColors(containerColor = Tinta, contentColor = Color.White),
        )
        Spacer(Modifier.height(12.dp))
        BotonGoogle(vm, estado.cargandoGoogle)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text("¿No tienes cuenta?", style = MaterialTheme.typography.bodyMedium, color = TextoAfiche)
            BotonTexto("Crear cuenta", alCrearCuenta, color = Tinta)
        }
        Spacer(Modifier.weight(1f).height(32.dp))
        Row(Modifier.padding(vertical = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icono(R.drawable.ic_lock, null, tinte = TextoAfiche, tamano = 18.dp)
            Text("Tu número y tu dirección nunca se muestran a otras personas.",
                style = MaterialTheme.typography.bodySmall, color = TextoAfiche)
        }
    }
}

/** CU-01 · Crear cuenta con consentimiento informado (Ley 21.719). */
@Composable
fun RegistroPantalla(alVolver: () -> Unit, alVerPrivacidad: () -> Unit, vm: AuthViewModel = koinViewModel()) {
    val estado by vm.estado.collectAsStateWithLifecycle()
    var nombre by rememberSaveable { mutableStateOf("") }
    var correo by rememberSaveable { mutableStateOf("") }
    var clave by rememberSaveable { mutableStateOf("") }
    var acepta by rememberSaveable { mutableStateOf(false) }
    val foco = LocalFocusManager.current

    Scaffold(topBar = { BarraSuperior("Crear cuenta", alVolver) }) { relleno ->
        Column(
            Modifier.fillMaxSize().padding(relleno).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Así te verán las demás personas en el chat. No uses tu apellido completo ni tu dirección.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(nombre, { if (it.length <= 40) nombre = it; vm.limpiarError() }, label = { Text("Nombre visible") },
                placeholder = { Text("Francisca R.") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                supportingText = { Text("${nombre.length} / 40") })
            OutlinedTextField(correo, { correo = it; vm.limpiarError() }, label = { Text("Correo") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
            var visible by rememberSaveable { mutableStateOf(false) }
            OutlinedTextField(clave, { clave = it; vm.limpiarError() }, label = { Text("Contraseña") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Al menos 8 caracteres") },
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { foco.clearFocus() }),
                trailingIcon = {
                    IconButton(onClick = { visible = !visible }) {
                        Icono(if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                            if (visible) "Ocultar contraseña" else "Mostrar contraseña")
                    }
                })
            Row(verticalAlignment = Alignment.Top) {
                Checkbox(acepta, { acepta = it; vm.limpiarError() }, colors = CheckboxDefaults.colors())
                Column(Modifier.padding(top = 12.dp)) {
                    Text(
                        "Acepto que EntrePatitas trate mis datos para publicar reportes y avisarme de coincidencias. " +
                            "Mi ubicación exacta, mi correo y mi teléfono no se muestran a nadie.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    BotonTexto("Leer la política de privacidad", alVerPrivacidad)
                }
            }
            MensajeError(estado.error)
            BotonPrincipal("Crear cuenta", { foco.clearFocus(); vm.registrarse(nombre, correo, clave, acepta) },
                Modifier.fillMaxWidth(), cargando = estado.cargando)
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Política de privacidad resumida (Ley 19.628 y su reforma, Ley 21.719). */
@Composable
fun PrivacidadPantalla(alVolver: () -> Unit) {
    Scaffold(topBar = { BarraSuperior("Privacidad", alVolver) }) { relleno ->
        Column(Modifier.fillMaxSize().padding(relleno).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SECCIONES_PRIVACIDAD.forEach { (titulo, texto) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(titulo, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private val SECCIONES_PRIVACIDAD = listOf(
    "Qué datos usamos" to "Tu nombre visible, tu correo para iniciar sesión, los reportes que publicas (fotos, rasgos del animal, fecha y lugar) y los mensajes de los chats que se abren tras una coincidencia.",
    "Tu ubicación" to "El permiso de ubicación se pide solo al publicar un reporte o al explorar el mapa. El mapa nunca muestra el punto exacto: muestra una zona aproximada de 250 metros. El punto exacto solo se usa para calcular las coincidencias. Al publicar, tu posición se usa solo en el teléfono para comprobar que el lugar marcado esté a menos de 3 km de ti; no se envía al servidor.",
    "Tus fotos" to "Antes de subirlas, la aplicación las comprime y elimina sus metadatos (incluida la posición GPS). Solo las ven las personas con sesión iniciada.",
    "Tu identidad" to "Tu correo y tu teléfono no se muestran a nadie. Quien reporta un avistamiento queda oculto hasta que acepta hablar por el chat.",
    "Cuánto tiempo" to "Cada reporte dura 30 días y puedes renovarlo. Los reportes caducados dejan de mostrarse en el mapa.",
    "Tus derechos" to "Conforme a la Ley 19.628 y a su reforma (Ley 21.719), puedes acceder a tus datos, corregirlos, eliminarlos u oponerte a su uso. Puedes eliminar tu cuenta y todos sus datos desde Perfil o desde la página web del proyecto.",
    "Seguridad" to "Toda la comunicación está cifrada (HTTPS). Cada persona solo puede modificar sus propios reportes, gracias a las políticas de seguridad de la base de datos.",
)

/** 14 · Cuenta suspendida por un administrador (RF-18). */
@Composable
fun SuspendidaPantalla(cuenta: Cuenta, alCerrarSesion: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(64.dp))
        Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.errorContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icono(R.drawable.ic_warning_fill1, null, tinte = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(32.dp))
        val hasta = cuenta.suspendidoHasta?.let {
            val f = it.atZone(FormatoFecha.ZONA)
            "${f.dayOfMonth} de ${f.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.forLanguageTag("es-CL"))}"
        }
        Text(if (hasta != null) "Tu cuenta está suspendida hasta el $hasta" else "Tu cuenta está suspendida",
            style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(16.dp))
        Text("Un administrador revisó una denuncia sobre tu actividad. Hasta esa fecha no puedes publicar ni usar el chat.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        TarjetaAviso(R.drawable.ic_info, "Si crees que es un error, escríbenos desde la página web del proyecto.")
        Spacer(Modifier.weight(1f))
        BotonContorno("Cerrar sesión", alCerrarSesion, Modifier.fillMaxWidth().padding(bottom = 24.dp), icono = R.drawable.ic_logout)
    }
}

/** Pantalla de carga inicial y de error de conexión. */
@Composable
fun InicioPantalla(error: String?, alReintentar: () -> Unit, alCerrarSesion: () -> Unit) {
    Box(Modifier.fillMaxSize().background(AmarilloAfiche), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier.padding(32.dp)) {
            SimboloUmbral(Modifier.size(88.dp).semantics { contentDescription = "EntrePatitas" })
            if (error == null) {
                CircularProgressIndicator(color = Tinta)
            } else {
                Text(error, style = MaterialTheme.typography.bodyLarge, color = TextoAfiche)
                Button(onClick = alReintentar, colors = ButtonDefaults.buttonColors(containerColor = Tinta, contentColor = Color.White),
                    shape = CircleShape, modifier = Modifier.heightIn(min = 48.dp)) { Text("Reintentar", style = MaterialTheme.typography.labelLarge) }
                BotonTexto("Cerrar sesión", alCerrarSesion, color = Tinta)
            }
        }
    }
}

