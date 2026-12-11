package com.example.yooopquizz

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

// ============================================================================================
//  PALETTE — à ajuster en un seul endroit pour coller exactement à l'identité du club
// ============================================================================================
val TigerOrange = Color(0xFFFF7A00)   // couleur principale (boutons, accents)
val TigerYellow = Color(0xFFFFC21A)   // accent chaud (code de partie, podium, bandeau « en cours »)
val TigerInk    = Color(0xFF14110F)   // fond très sombre
val TigerCream  = Color(0xFFFFF3E0)   // texte clair
val TigerGreen  = Color(0xFF3DDC84)   // bonne réponse
val TigerRed    = Color(0xFFFF5A5F)   // mauvaise réponse
private val Panel = Color(0xFF3A2E26) // fond des cartes

private val Scheme = darkColorScheme(
    primary = TigerOrange, onPrimary = TigerInk, secondary = TigerYellow, onSecondary = TigerInk,
    background = TigerInk, onBackground = TigerCream, surface = TigerInk, onSurface = TigerCream,
    surfaceVariant = Panel, onSurfaceVariant = TigerCream, error = TigerRed, outline = TigerOrange,
    surfaceContainerHighest = Panel, surfaceContainerHigh = Color(0xFF30261F), surfaceContainer = Color(0xFF2A211B)
)

private val base = Typography()
private val Type = base.copy(
    displayLarge = base.displayLarge.copy(fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic),
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Bold)
)

@Composable
fun YooopTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Type,
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp))) {
        CompositionLocalProvider(LocalContentColor provides TigerCream) {
            Box(Modifier.fillMaxSize()) { StripeBackground(); content() }
        }
    }
}

// ============================================================================================
//  FOND : bandes de pelage de tigre qui défilent lentement
// ============================================================================================
@Composable
fun StripeBackground() {
    val t = rememberInfiniteTransition(label = "stripes")
    val shift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(16000, easing = LinearEasing)), label = "shift")
    Canvas(Modifier.fillMaxSize()) {
        drawRect(TigerInk)
        val gap = 64.dp.toPx()
        val widths = floatArrayOf(18f, 30f, 12f, 24f, 16f).map { it.dp.toPx() }
        val offset = shift * gap * widths.size                   // période = 5 bandes → boucle sans à-coup
        rotate(-18f, pivot = center) {
            for (i in -14..14) {
                drawRect(TigerOrange.copy(alpha = 0.13f),
                    topLeft = Offset(i * gap + offset - gap * 4, -size.height),
                    size = Size(widths[((i % 5) + 5) % 5], size.height * 3))
            }
        }
    }
}

// ============================================================================================
//  BOUTONS « bondissants »
// ============================================================================================
@Composable
private fun pressScale(src: MutableInteractionSource): Float {
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.93f else 1f, spring(dampingRatio = 0.4f, stiffness = 500f), label = "press")
    return s
}

@Composable
fun YButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    val s = pressScale(src)
    Button(onClick = onClick, modifier = modifier.graphicsLayer { scaleX = s; scaleY = s }, enabled = enabled,
        interactionSource = src, shape = RoundedCornerShape(50),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = TigerOrange, contentColor = TigerInk,
            disabledContainerColor = Panel, disabledContentColor = TigerCream.copy(alpha = 0.45f))) {
        ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Black)) { content() }
    }
}

@Composable
fun YOutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    val s = pressScale(src)
    OutlinedButton(onClick = onClick, modifier = modifier.graphicsLayer { scaleX = s; scaleY = s }, enabled = enabled,
        interactionSource = src, shape = RoundedCornerShape(50),
        border = BorderStroke(2.dp, if (enabled) TigerOrange else Panel),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = TigerOrange, disabledContentColor = TigerCream.copy(alpha = 0.4f))) {
        ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold)) { content() }
    }
}

// ============================================================================================
//  ÉLÉMENTS ANIMÉS
// ============================================================================================
/** Apparition « pop » (ressort) à chaque changement de [key] — utilisée pour les énoncés. */
@Composable
fun PopIn(key: Any, content: @Composable () -> Unit) {
    val scale = remember(key) { Animatable(0.8f) }
    val alpha = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        launch { scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 300f)) }
        alpha.animateTo(1f, tween(180))
    }
    Box(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value; this.alpha = alpha.value }) { content() }
}

/** Bandeau de résultat qui « pop » à chaque changement de message. */
@Composable
fun Banner(text: String, color: Color) {
    if (text.isBlank()) return
    AnimatedContent(targetState = text to color, label = "banner",
        transitionSpec = { (scaleIn(spring(Spring.DampingRatioMediumBouncy)) + fadeIn()) togetherWith fadeOut() }) { (t, c) ->
        Surface(color = c, contentColor = TigerInk, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Text(t, Modifier.padding(14.dp), fontWeight = FontWeight.Black, fontSize = 18.sp)
        }
    }
}

/** Code de partie façon ticket, légèrement penché. */
@Composable
fun CodeTicket(code: String) {
    Surface(color = TigerYellow, contentColor = TigerInk, shape = RoundedCornerShape(18.dp), modifier = Modifier.rotate(-2f)) {
        Column(Modifier.padding(horizontal = 22.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("CODE DE LA PARTIE", fontSize = 12.sp, fontWeight = FontWeight.Black)
            Text(code, fontSize = 48.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, letterSpacing = 8.sp)
        }
    }
}

@Composable
fun BouncingBall() {
    val t = rememberInfiniteTransition(label = "ball")
    val up by t.animateFloat(0f, 1f, infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "up")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "spin")
    Box(Modifier.height(140.dp), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.width((56 - 24 * up).dp).height(10.dp).background(Color.Black.copy(alpha = 0.4f), CircleShape))
        Text("🏐", fontSize = 72.sp, modifier = Modifier.graphicsLayer { translationY = -up * 90.dp.toPx() - 8.dp.toPx(); rotationZ = spin })
    }
}

/** Classement avec médailles ; le premier est mis en avant. */
@Composable
fun BoardList(rows: List<Pair<String, Int>>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (rows.isEmpty()) Text("Aucun joueur pour l'instant.")
        rows.forEachIndexed { i, (n, s) ->
            Surface(color = if (i == 0) TigerYellow else Panel, contentColor = if (i == 0) TigerInk else TigerCream,
                shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().animateContentSize()) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(listOf("🥇", "🥈", "🥉").getOrNull(i) ?: "${i + 1}.", fontSize = 20.sp, modifier = Modifier.width(40.dp))
                    Text(n, Modifier.weight(1f), fontWeight = FontWeight.ExtraBold)
                    Text("$s pts", fontWeight = FontWeight.Black)
                }
            }
        }
    }
}
