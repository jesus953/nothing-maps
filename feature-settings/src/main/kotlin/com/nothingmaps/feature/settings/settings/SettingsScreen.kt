package com.nothingmaps.feature.settings.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.CarVoiceMode
import com.nothingmaps.core.model.FontRole
import com.nothingmaps.core.nav.SettingsDest
import com.nothingmaps.core.ui.components.basic.NCard
import com.nothingmaps.core.ui.components.basic.NDivider
import com.nothingmaps.core.ui.components.basic.NIconButton
import com.nothingmaps.core.ui.components.basic.NSectionHeader
import com.nothingmaps.core.ui.components.basic.NToggle
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme
import com.nothingmaps.feature.settings.R

/** `SettingsDest` en `NothingNavHost` (D-46 + G.17): se abre desde el círculo del icono de usuario
 *  de Explorar y desde la pestaña «Tú» (feature-search, fuera de este encargo — ver `NothingNavHost`). */
fun NavGraphBuilder.settingsScreen(onClose: () -> Unit) {
    composable<SettingsDest> {
        SettingsRoute(onClose = onClose)
    }
}

@Composable
private fun SettingsRoute(onClose: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                SettingsEffect.Close -> onClose()
            }
        }
    }
    SettingsScreen(state = state, onEvent = viewModel::onEvent, onBack = onClose)
}

/** `internal` (no `private`) para que [com.nothingmaps.feature.settings.settings.SettingsScreenTest]
 *  (Roborazzi) pueda capturarla directamente con estados fijos, sin pasar por el ViewModel. */
@Composable
internal fun SettingsScreen(state: SettingsUiState, onEvent: (SettingsEvent) -> Unit, onBack: () -> Unit) {
    var pendingRole by remember { mutableStateOf<FontRole?>(null) }
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val role = pendingRole
        pendingRole = null
        if (uri != null && role != null) {
            onEvent(SettingsEvent.FontPicked(role, uri.toString()))
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(NColors.negro)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NIconButton(icon = NIcons.atras, contentDescription = stringResource(R.string.cd_settings_back), onClick = onBack)
            Text(
                text = stringResource(R.string.settings_title),
                style = NTheme.typography.title,
                color = NColors.g95,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
        ) {
            // Idioma (Android 13+): abre la pantalla de idioma por app del sistema. Antes de la 13 no existe y no se muestra.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                item {
                    NSectionHeader(title = stringResource(R.string.settings_section_general))
                    NCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                        LanguageRow()
                    }
                }
            }
            item {
                NSectionHeader(title = stringResource(R.string.settings_section_map))
                NCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    // Estilo: tocar alterna Nothing (rojo) ↔ Essential (todo lo rojo en #FCC700); se aplica en caliente.
                    Box(modifier = Modifier.clickable { onEvent(SettingsEvent.StyleClicked) }) {
                        SettingsRow(
                            icon = NIcons.capas,
                            title = stringResource(R.string.settings_map_style),
                            subtitle = stringResource(
                                if (state.essentialStyle) R.string.settings_style_essential_value else R.string.settings_map_style_value,
                            ),
                        ) {
                            Text(
                                text = stringResource(
                                    if (state.essentialStyle) R.string.settings_style_essential else R.string.settings_map_style_badge,
                                ).uppercase(),
                                style = NTheme.typography.mono,
                                color = NColors.rojo,
                            )
                        }
                    }
                    NDivider(startIndent = 20.dp)
                    // «Mostrar negocios en el mapa»: apagado oculta solo tiendas, bares, bancos, hoteles…; los
                    // emblemáticos (iglesias, castillos, miradores…) y tus guardados siguen. Se aplica en caliente.
                    SettingsRow(
                        icon = NIcons.mapa,
                        title = stringResource(R.string.settings_show_businesses),
                        subtitle = stringResource(R.string.settings_show_businesses_subtitle),
                    ) {
                        NToggle(
                            checked = state.showBusinesses,
                            onCheckedChange = { onEvent(SettingsEvent.ShowBusinessesToggled(it)) },
                        )
                    }
                    NDivider(startIndent = 20.dp)
                    // «Radares en el mapa» (F10): solo Explorar; navegando en coche se ven y avisan siempre.
                    SettingsRow(
                        icon = NIcons.radar,
                        title = stringResource(R.string.settings_show_radars),
                        subtitle = stringResource(R.string.settings_show_radars_subtitle),
                    ) {
                        NToggle(
                            checked = state.showRadars,
                            onCheckedChange = { onEvent(SettingsEvent.ShowRadarsToggled(it)) },
                        )
                    }
                }
            }
            item {
                NSectionHeader(title = stringResource(R.string.settings_section_navigation))
                NCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    // Voz de Hera (F10): dos interruptores independientes.
                    SettingsRow(
                        icon = NIcons.altavoz,
                        title = stringResource(R.string.settings_voice_guidance),
                        subtitle = stringResource(R.string.settings_voice_guidance_subtitle),
                    ) {
                        NToggle(
                            checked = state.voiceGuidance,
                            onCheckedChange = { onEvent(SettingsEvent.VoiceGuidanceToggled(it)) },
                        )
                    }
                    NDivider(startIndent = 20.dp)
                    SettingsRow(
                        icon = NIcons.mic,
                        title = stringResource(R.string.settings_hera_phrases),
                        subtitle = stringResource(R.string.settings_hera_phrases_subtitle),
                    ) {
                        NToggle(
                            checked = state.heraPhrases,
                            onCheckedChange = { onEvent(SettingsEvent.HeraPhrasesToggled(it)) },
                        )
                    }
                    NDivider(startIndent = 20.dp)
                    SettingsRow(
                        icon = NIcons.navegar,
                        title = stringResource(R.string.settings_voice_auto_go),
                        subtitle = stringResource(R.string.settings_voice_auto_go_subtitle),
                    ) {
                        NToggle(
                            checked = state.voiceAutoGo,
                            onCheckedChange = { onEvent(SettingsEvent.VoiceAutoGoToggled(it)) },
                        )
                    }
                    NDivider(startIndent = 20.dp)
                    SettingsRow(
                        icon = NIcons.web,
                        title = stringResource(R.string.settings_voice_online),
                        subtitle = stringResource(R.string.settings_voice_online_subtitle),
                    ) {
                        NToggle(
                            checked = state.voiceOnline,
                            onCheckedChange = { onEvent(SettingsEvent.VoiceOnlineToggled(it)) },
                        )
                    }
                    NDivider(startIndent = 20.dp)
                    SettingsRow(
                        icon = NIcons.marcador,
                        title = stringResource(R.string.settings_open_place_sheet),
                        subtitle = stringResource(R.string.settings_open_place_sheet_subtitle),
                    ) {
                        NToggle(
                            checked = state.openPlaceSheet,
                            onCheckedChange = { onEvent(SettingsEvent.OpenPlaceSheetToggled(it)) },
                        )
                    }
                }
            }
            item {
                NSectionHeader(title = stringResource(R.string.settings_section_map_skin))
                NCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    MapSkinSelector(skin = state.mapSkin, onChosen = { onEvent(SettingsEvent.MapSkinChosen(it)) })
                }
            }
            item {
                NSectionHeader(title = stringResource(R.string.settings_section_auto))
                NCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    CarVoiceSelector(
                        mode = state.carVoiceMode,
                        onChosen = { onEvent(SettingsEvent.CarVoiceModeChosen(it)) },
                    )
                    NDivider(startIndent = 20.dp)
                    MediaKeyToggle()
                }
            }
            item {
                NSectionHeader(title = stringResource(R.string.settings_section_typography))
                Text(
                    text = stringResource(R.string.settings_typography_subtitle),
                    style = NTheme.typography.body2,
                    color = NColors.g57,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                )
                NCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    FontRole.entries.forEachIndexed { index, role ->
                        if (index != 0) NDivider(startIndent = 20.dp)
                        FontRoleSection(
                            role = role,
                            row = state.fonts[role] ?: FontRowUi(role = role),
                            onPick = { pendingRole = role; fontPicker.launch(FONT_MIME_TYPES) },
                            onReset = { onEvent(SettingsEvent.FontReset(role)) },
                            onErrorDismissed = { onEvent(SettingsEvent.FontErrorDismissed(role)) },
                        )
                    }
                }
            }
            item {
                NSectionHeader(title = stringResource(R.string.settings_section_about))
                NCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                        AboutLine(R.string.settings_about_osm)
                        AboutLine(R.string.settings_about_tiles)
                        AboutLine(R.string.settings_about_maplibre)
                        AboutLine(R.string.settings_about_valhalla)
                        AboutLine(R.string.settings_about_photon)
                        AboutLine(R.string.settings_about_fonts)
                        AboutLine(R.string.settings_about_glyph)
                        AboutLine(R.string.settings_about_trademark, last = true)
                    }
                }
            }
        }
    }
}

/**
 * «Skin del mapa»: el mapa Nothing de siempre o Neon Coast (motor propio). Vale para el móvil y para el coche; la
 * hora, el clima y el color de la ruta de la skin se cambian desde los ajustes del coche.
 */
@Composable
private fun MapSkinSelector(skin: String, onChosen: (String) -> Unit) {
    val options = listOf("nothing" to R.string.settings_map_skin_nothing, "minimap" to R.string.settings_map_skin_neon_coast)
    Column {
        options.forEachIndexed { index, (id, label) ->
            if (index != 0) NDivider(startIndent = 54.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onChosen(id) }
                    .heightIn(min = 54.dp)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painter = painterResource(NIcons.mapa), contentDescription = null, tint = NColors.g57, modifier = Modifier.size(20.dp))
                Text(
                    text = stringResource(label),
                    style = NTheme.typography.body,
                    color = if (id == skin) NColors.g95 else NColors.g57,
                    modifier = Modifier.weight(1f).padding(start = 14.dp),
                )
                if (id == skin) Box(modifier = Modifier.size(8.dp).background(NColors.rojo, CircleShape))
            }
        }
    }
}

/**
 * Android Auto → «Voz en el coche» (petición del cliente, 8-oct): desplegable con lo que dice Hera mientras el móvil
 * está conectado al coche. La fila muestra la opción vigente; al tocarla se abren las cuatro y se marca la elegida.
 */
@Composable
private fun CarVoiceSelector(mode: CarVoiceMode, onChosen: (CarVoiceMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Box(modifier = Modifier.clickable { expanded = !expanded }) {
            SettingsRow(
                icon = NIcons.coche,
                title = stringResource(R.string.settings_car_voice),
                subtitle = stringResource(carVoiceLabel(mode)),
            ) {
                Text(
                    text = if (expanded) "−" else "+",
                    style = NTheme.typography.mono,
                    color = NColors.g57,
                )
            }
        }
        if (expanded) {
            CarVoiceMode.entries.forEach { option ->
                NDivider(startIndent = 54.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onChosen(option); expanded = false }
                        .heightIn(min = 48.dp)
                        .padding(start = 54.dp, end = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(carVoiceLabel(option)),
                        style = NTheme.typography.body,
                        color = if (option == mode) NColors.g95 else NColors.g57,
                        modifier = Modifier.weight(1f),
                    )
                    if (option == mode) {
                        Box(modifier = Modifier.size(8.dp).background(NColors.rojo, CircleShape))
                    }
                }
            }
        }
    }
}

/**
 * Android Auto → «Entrada como multimedia»: enciende o apaga el servicio de multimedia con el que la app se cuela en
 * el menú del coche (`CarMediaService` de :feature-auto, la «llave multimedia» del 17-oct). Sirve para probar en el
 * coche real, sin ordenador, si la app entra mejor con el disfraz o sin él. El estado es el del propio componente
 * (PackageManager), así que sobrevive a reinicios sin guardar nada más.
 */
@Composable
private fun MediaKeyToggle() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val component = remember { android.content.ComponentName(context.packageName, MEDIA_KEY_SERVICE) }
    var enabled by remember {
        mutableStateOf(
            context.packageManager.getComponentEnabledSetting(component) !=
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
        )
    }
    SettingsRow(
        icon = NIcons.coche,
        title = stringResource(R.string.settings_car_media_key),
        subtitle = stringResource(
            if (enabled) R.string.settings_car_media_key_on else R.string.settings_car_media_key_off,
        ),
    ) {
        NToggle(
            checked = enabled,
            onCheckedChange = { on ->
                runCatching {
                    context.packageManager.setComponentEnabledSetting(
                        component,
                        if (on) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                        else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        android.content.pm.PackageManager.DONT_KILL_APP,
                    )
                    enabled = on
                }
            },
        )
    }
}

/**
 * «Idioma»: muestra el idioma en que está la interfaz (el de [Lang.current], que sigue la misma regla que los
 * recursos) y al tocarla abre el idioma por app de Android 13+ (`locales_config.xml` del módulo :app).
 */
@Composable
private fun LanguageRow() {
    val context = LocalContext.current
    // Se relee al cambiar la configuración (el sistema recrea la actividad con el idioma nuevo).
    LocalConfiguration.current
    val name = when (Lang.current) {
        Lang.ES -> "Español"
        Lang.EN -> "English"
        Lang.PT -> "Português (Brasil)"
        Lang.PT_PT -> "Português (Portugal)"
    }
    Box(
        modifier = Modifier.clickable {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            }
        },
    ) {
        SettingsRow(icon = NIcons.web, title = stringResource(R.string.settings_language), subtitle = name) {}
    }
}

// :feature-settings no depende de :feature-auto: el servicio se nombra por su clase.
private const val MEDIA_KEY_SERVICE = "com.nothingmaps.feature.auto.media.CarMediaService"

private fun carVoiceLabel(mode: CarVoiceMode): Int = when (mode) {
    CarVoiceMode.TODO -> R.string.settings_car_voice_all
    CarVoiceMode.SOLO_RADARES -> R.string.settings_car_voice_radars
    CarVoiceMode.SOLO_MANIOBRAS -> R.string.settings_car_voice_maneuvers
    CarVoiceMode.PITIDO -> R.string.settings_car_voice_beep
    CarVoiceMode.NADA -> R.string.settings_car_voice_none
}

// Cualquier fichero: los gestores etiquetan .otf/.ttf de formas muy distintas (algunos, sin tipo) y el selector los
// ocultaba. Es seguro: AndroidUserFontsRepository valida con Typeface.createFromFile y rechaza lo que no sea fuente.
private val FONT_MIME_TYPES = arrayOf("*/*")

/**
 * Fila «estilo Ajustes» (maqueta 11_ajustes: icono + título/subtítulo apilados + control a la
 * derecha — toggle, valor fijo…), distinta de [com.nothingmaps.core.ui.components.basic.NDataRow]
 * (§7.2, que pone el subtítulo en la misma línea con «·»: la fila de la ficha de lugar, no esta).
 * Sin subtítulo la fila mide 54 dp; con él, 64 dp (brief §9.9 «filas 54/64»).
 */
@Composable
private fun SettingsRow(icon: Int, title: String, subtitle: String? = null, trailing: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = if (subtitle != null) 64.dp else 54.dp).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = NColors.g57,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f).padding(start = 14.dp, end = 12.dp)) {
            Text(text = title, style = NTheme.typography.body, color = NColors.g95)
            if (subtitle != null) {
                Text(text = subtitle, style = NTheme.typography.body2, color = NColors.g57)
            }
        }
        trailing()
    }
}

/** Fila de un rol de tipografía (G.17): nombre del rol + fuente actual (de fábrica o el fichero
 *  importado), vista previa en vivo en la tipografía real del rol (se actualiza sola en cuanto
 *  `LocalNFonts` cambia, D-16), «Elegir fichero…»/«Restablecer» y el aviso amarillo si falló. */
@Composable
private fun FontRoleSection(
    role: FontRole,
    row: FontRowUi,
    onPick: () -> Unit,
    onReset: () -> Unit,
    onErrorDismissed: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(text = roleLabel(role), style = NTheme.typography.body, color = NColors.g95)
                Text(
                    text = row.fileName ?: factoryName(role),
                    style = NTheme.typography.body2,
                    color = NColors.g57,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Vista previa en vivo (textos de las maquetas): ancho acotado para que un nombre de
            // lugar largo («Castillo del Cerro») no se salga de la tarjeta.
            Text(
                text = previewText(role),
                style = previewStyle(role),
                color = NColors.g95,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 150.dp),
            )
        }
        Row(modifier = Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            ActionText(text = pickLabel(role), onClick = onPick)
            if (row.isCustom) {
                ActionText(text = stringResource(R.string.settings_font_reset), onClick = onReset)
            }
        }
        if (row.error) {
            Row(
                modifier = Modifier.padding(top = 8.dp).clickable(onClick = onErrorDismissed),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(NIcons.aviso),
                    contentDescription = null,
                    tint = NColors.amarillo,
                    modifier = Modifier.size(15.dp).padding(end = 8.dp),
                )
                Text(text = stringResource(R.string.settings_font_error), style = NTheme.typography.body2, color = NColors.g95)
            }
        }
    }
}

@Composable
private fun ActionText(text: String, onClick: () -> Unit) {
    Text(
        text = text.uppercase(),
        style = NTheme.typography.monoSmall,
        color = NColors.rojo,
        modifier = Modifier.wrapContentWidth().clickable(onClick = onClick),
    )
}

@Composable
private fun AboutLine(@androidx.annotation.StringRes textRes: Int, last: Boolean = false) {
    Text(
        text = stringResource(textRes),
        style = NTheme.typography.body2,
        color = NColors.g57,
        modifier = Modifier.padding(bottom = if (last) 0.dp else 10.dp),
    )
}

@Composable
private fun roleLabel(role: FontRole): String = stringResource(
    when (role) {
        FontRole.UI -> R.string.settings_font_role_ui
        FontRole.MONO -> R.string.settings_font_role_mono
        FontRole.DOT -> R.string.settings_font_role_dot
    },
)

@Composable
private fun factoryName(role: FontRole): String = stringResource(
    when (role) {
        FontRole.UI -> R.string.settings_font_factory_ui
        FontRole.MONO -> R.string.settings_font_factory_mono
        FontRole.DOT -> R.string.settings_font_factory_dot
    },
)

/** «Elegir fichero…» (mismo texto para los tres roles; el selector SAF ya filtra por .ttf/.otf).
 *  Recibe [role] por si algún rol necesita matizarlo más adelante. */
@Composable
@Suppress("UNUSED_PARAMETER")
private fun pickLabel(role: FontRole): String = stringResource(R.string.settings_font_pick)

@Composable
private fun previewText(role: FontRole): String = stringResource(
    when (role) {
        FontRole.UI -> R.string.settings_font_preview_ui
        FontRole.MONO -> R.string.settings_font_preview_mono
        FontRole.DOT -> R.string.settings_font_preview_dot
    },
)

@Composable
private fun previewStyle(role: FontRole) = when (role) {
    FontRole.UI -> NTheme.typography.body
    FontRole.MONO -> NTheme.typography.mono
    FontRole.DOT -> NTheme.typography.midDot.copy(fontSize = 28.sp)
}

@Preview(name = "Ajustes", widthDp = 412, heightDp = 1400, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SettingsScreenPreview() {
    NothingTheme {
        SettingsScreen(
            state = SettingsUiState(
                openPlaceSheet = true,
                fonts = FontRole.entries.associateWith { FontRowUi(role = it) },
                loading = false,
            ),
            onEvent = {},
            onBack = {},
        )
    }
}

@Preview(name = "Ajustes — fuente propia con error", widthDp = 412, heightDp = 1400, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SettingsScreenCustomFontPreview() {
    NothingTheme {
        SettingsScreen(
            state = SettingsUiState(
                openPlaceSheet = false,
                fonts = mapOf(
                    FontRole.UI to FontRowUi(role = FontRole.UI, isCustom = true, fileName = "ui.ttf"),
                    FontRole.MONO to FontRowUi(role = FontRole.MONO, error = true),
                    FontRole.DOT to FontRowUi(role = FontRole.DOT),
                ),
                loading = false,
            ),
            onEvent = {},
            onBack = {},
        )
    }
}
