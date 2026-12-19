package com.nothingmaps.core.ui.components.composite

import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme
import com.nothingmaps.core.ui.theme.nShadow

/**
 * Buscador (brief §9.1 «flotante», §9.2 «editable»): mismo bloque 380×54 dp, radio 27, fondo `g11`
 * en ambos modos (el brief no separa un fondo distinto para el campo editable de 9.2 más allá de
 * «fondo negro» de la pantalla; se mantiene `g11` para no inventar un color nuevo). `FLOATING`
 * (01): icono `buscar` + placeholder + `mic` + avatar. `EDITABLE` (02): `atras` + texto tecleado
 * con **cursor rojo 2×22** (parpadeo) + `cerrar`.
 */
enum class NSearchBarMode { FLOATING, EDITABLE }

@Composable
fun NSearchBar(
    mode: NSearchBarMode,
    modifier: Modifier = Modifier,
    query: String = "",
    onQueryChange: (String) -> Unit = {},
    autoFocus: Boolean = false,
    onBackClick: () -> Unit = {},
    onClearClick: () -> Unit = {},
    onMicClick: () -> Unit = {},
    onAvatarClick: () -> Unit = {},
    onClick: () -> Unit = {},
    showMic: Boolean = false,
    listening: Boolean = false,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .nShadow(elevation = if (mode == NSearchBarMode.FLOATING) 6.dp else 0.dp, shape = NShapes.pill)
            .clip(NShapes.pill)
            .background(NColors.g11, NShapes.pill)
            .then(if (mode == NSearchBarMode.EDITABLE) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (mode) {
            NSearchBarMode.FLOATING -> {
                Icon(
                    painter = painterResource(NIcons.buscar),
                    contentDescription = stringResource(R.string.cd_search),
                    tint = NColors.g79,
                    modifier = Modifier.padding(start = 14.dp).size(22.dp),
                )
                Text(
                    text = stringResource(R.string.search_placeholder),
                    style = NTheme.typography.body.copy(fontSize = 16.sp),
                    color = NColors.g57,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                )
                Icon(
                    painter = painterResource(NIcons.mic),
                    contentDescription = stringResource(R.string.cd_voice),
                    tint = NColors.g79,
                    modifier = Modifier.clickable(onClick = onMicClick).size(22.dp),
                )
                Box(
                    modifier = Modifier
                        .padding(start = 10.dp, end = 4.dp)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(NColors.g20, CircleShape)
                        .clickable(onClick = onAvatarClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(NIcons.usuario),
                        contentDescription = stringResource(R.string.cd_account),
                        tint = NColors.g95,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            NSearchBarMode.EDITABLE -> {
                Icon(
                    painter = painterResource(NIcons.atras),
                    contentDescription = stringResource(R.string.cd_back),
                    tint = NColors.g95,
                    modifier = Modifier.clickable(onClick = onBackClick).padding(start = 12.dp).size(22.dp),
                )
                Box(
                    modifier = Modifier.weight(1f).fillMaxHeight().padding(start = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    // BasicTextField real (campo editable, no un `Text` decorativo). `cursorBrush`
                    // solo tiñe el cursor de la plataforma de rojo: Compose no expone su grosor
                    // ni su alto por separado, así que el «2×22 dp» del brief no se puede fijar
                    // sin reimplementar el cursor a mano; se deja constancia aquí en vez de
                    // inventar una medida que no es la del sistema.
                    val focusRequester = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        textStyle = NTheme.typography.body.copy(fontSize = 17.sp, color = NColors.g95),
                        singleLine = true,
                        cursorBrush = SolidColor(NColors.rojo),
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    )
                    if (listening && query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.voice_listening_field),
                            style = NTheme.typography.body.copy(fontSize = 17.sp),
                            color = NColors.g48,
                        )
                    }
                    // Al abrir la búsqueda el campo ya está activo y el teclado fuera (sin segundo toque).
                    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                    androidx.compose.runtime.LaunchedEffect(autoFocus) {
                        if (autoFocus) {
                            focusRequester.requestFocus()
                            keyboard?.show()
                        }
                    }
                }
                when {
                    // Escuchando (boceto F10-B): disco rojo 36 dp con el micro en blanco; tocarlo para.
                    listening -> Box(
                        modifier = Modifier
                            .padding(end = 9.dp)
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(NColors.rojo, CircleShape)
                            .clickable(onClick = onMicClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(NIcons.mic),
                            contentDescription = stringResource(R.string.cd_voice),
                            tint = NColors.blanco,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    showMic && query.isEmpty() -> Icon(
                        painter = painterResource(NIcons.mic),
                        contentDescription = stringResource(R.string.cd_voice),
                        tint = NColors.g79,
                        modifier = Modifier.clickable(onClick = onMicClick).padding(end = 16.dp).size(22.dp),
                    )
                    else -> Icon(
                        painter = painterResource(NIcons.cerrar),
                        contentDescription = stringResource(R.string.cd_close),
                        tint = NColors.g79,
                        modifier = Modifier.clickable(onClick = onClearClick).padding(end = 14.dp).size(20.dp),
                    )
                }
            }
        }
    }
}

@Preview(name = "NSearchBar — flotante", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NSearchBarFloatingPreview() {
    NothingTheme {
        NSearchBar(mode = NSearchBarMode.FLOATING, modifier = Modifier.padding(16.dp))
    }
}

@Preview(name = "NSearchBar — editable", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NSearchBarEditablePreview() {
    NothingTheme {
        NSearchBar(mode = NSearchBarMode.EDITABLE, query = "Castillo", modifier = Modifier.padding(16.dp))
    }
}
