package com.example.yooopquizz

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = QuizStore(File(filesDir, "quizzes"))
        setContent { YooopTheme { App(store) } }
    }
}

// ---------------------------------------------------------------- Navigation
@Composable
fun App(store: QuizStore) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences("quizmaster", Context.MODE_PRIVATE) }
    var screen by remember { mutableStateOf(if (Session.game != null) "host" else "role") }
    var busy by remember { mutableStateOf(false) }
    var edited by remember { mutableStateOf(Quiz()) }
    var quizzes by remember { mutableStateOf(store.list()) }
    var toDelete by remember { mutableStateOf<Quiz?>(null) }
    val game = Session.game

    BackHandler(enabled = screen != "role" && screen != "host") { screen = if (screen == "edit") "home" else "role" }

    fun play(q: Quiz) {
        if (q.questions.isEmpty()) { Toast.makeText(ctx, "Ce quizz n'a aucune question.", Toast.LENGTH_SHORT).show(); return }
        busy = true
        scope.launch {
            runCatching { HostGame.create(q) }
                .onSuccess { Session.game = it; screen = "host" }
                .onFailure { Toast.makeText(ctx, "Création impossible : ${it.message}", Toast.LENGTH_LONG).show() }
            busy = false
        }
    }

    Surface(Modifier.fillMaxSize(), color = Color.Transparent, contentColor = TigerCream) {
        when {
            screen == "edit" -> Editor(edited,
                onSave = { store.save(it); quizzes = store.list(); screen = "home" },
                onCancel = { screen = "home" })
            screen == "host" && game != null -> Host(game) { Session.stop(); screen = "home" }
            screen == "home" -> Home(quizzes, busy,
                onBack = { screen = "role" },
                onNew = { edited = Quiz(); screen = "edit" },
                onEdit = { edited = it; screen = "edit" },
                onPlay = { play(it) },
                onDelete = { toDelete = it })
            screen == "player" -> PlayerScreen(prefs) { screen = "role" }
            else -> RoleScreen(onHost = { screen = "home" }, onPlayer = { screen = "player" })
        }
    }
    toDelete?.let { q ->
        AlertDialog(onDismissRequest = { toDelete = null },
            title = { Text("Supprimer « ${q.title} » ?") },
            confirmButton = { TextButton(onClick = { store.delete(q.id); quizzes = store.list(); toDelete = null }) { Text("Supprimer") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Annuler") } })
    }
}

@Composable
fun RoleScreen(onHost: () -> Unit, onPlayer: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        BouncingBall()
        Text("YOOOP", style = MaterialTheme.typography.displayLarge, color = TigerOrange, modifier = Modifier.rotate(-4f))
        Text("QUIZZ", style = MaterialTheme.typography.displayLarge, color = TigerCream, modifier = Modifier.rotate(2f))
        Spacer(Modifier.height(20.dp))
        YButton(onClick = onHost, modifier = Modifier.fillMaxWidth().height(68.dp)) { Text("Je suis animateur", fontSize = 20.sp) }
        YOutlinedButton(onClick = onPlayer, modifier = Modifier.fillMaxWidth().height(68.dp)) { Text("Je suis joueur/euse", fontSize = 20.sp) }
    }
}

// ---------------------------------------------------------------- Animateur : liste des quizz
@Composable
fun Home(quizzes: List<Quiz>, busy: Boolean, onBack: () -> Unit, onNew: () -> Unit, onEdit: (Quiz) -> Unit,
         onPlay: (Quiz) -> Unit, onDelete: (Quiz) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            TextButton(onClick = onBack) { Text("← Accueil") }
            Text("Mes quizz", style = MaterialTheme.typography.headlineMedium)
            YButton(onClick = onNew) { Text("Nouveau quizz") }
            if (busy) Text("Création de la partie…")
        }
        items(quizzes, key = { it.id }) { q ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(q.title, style = MaterialTheme.typography.titleMedium)
                    Text("${q.questions.size} question(s)")
                    Row {
                        TextButton(enabled = !busy, onClick = { onPlay(q) }) { Text("Lancer") }
                        TextButton(onClick = { onEdit(q) }) { Text("Éditer") }
                        TextButton(onClick = { onDelete(q) }) { Text("Supprimer") }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Éditeur
private fun valid(q: Quiz) = q.title.isNotBlank() && q.questions.all { it.part1.isNotBlank() && it.accepted().isNotEmpty() }

@Composable
fun NumberField(label: String, value: Int, onChange: (Int) -> Unit) {
    OutlinedTextField(value.toString(), { v -> onChange(v.filter(Char::isDigit).take(4).toIntOrNull() ?: 0) }, singleLine = true,
        label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
fun Editor(initial: Quiz, onSave: (Quiz) -> Unit, onCancel: () -> Unit) {
    var q by remember { mutableStateOf(initial) }
    val ctx = LocalContext.current
    fun setQ(i: Int, nq: Question) { q = q.copy(questions = q.questions.toMutableList().also { it[i] = nq }) }

    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            OutlinedTextField(q.title, { q = q.copy(title = it) }, Modifier.fillMaxWidth(), label = { Text("Titre du quizz") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                YButton(onClick = {
                    if (valid(q)) onSave(q)
                    else Toast.makeText(ctx, "Complétez le titre, la 1re partie et la réponse de chaque question.", Toast.LENGTH_LONG).show()
                }) { Text("Enregistrer") }
                YOutlinedButton(onClick = onCancel) { Text("Annuler") }
            }
        }
        itemsIndexed(q.questions) { i, qu ->
            Card {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Question ${i + 1}", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(qu.part1, { setQ(i, qu.copy(part1 = it)) }, Modifier.fillMaxWidth(), label = { Text("1re partie de la question") })
                    NumberField("Points si trouvé avec la 1re partie", qu.points1) { setQ(i, qu.copy(points1 = it)) }
                    OutlinedTextField(qu.part2, { setQ(i, qu.copy(part2 = it)) }, Modifier.fillMaxWidth(),
                        label = { Text("2nde partie (affichée si personne ne trouve)") })
                    NumberField("Points si trouvé avec la 2nde partie", qu.points2) { setQ(i, qu.copy(points2 = it)) }
                    OutlinedTextField(qu.answers, { setQ(i, qu.copy(answers = it)) }, Modifier.fillMaxWidth(),
                        label = { Text("Réponse(s) acceptée(s), séparées par ;") })
                    Text("Majuscules, accents, espaces et ponctuation sont ignorés.", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { q = q.copy(questions = q.questions.toMutableList().also { l -> l.removeAt(i) }) }) { Text("Supprimer la question") }
                }
            }
        }
        item { YButton(onClick = { q = q.copy(questions = q.questions + Question()) }) { Text("+ Ajouter une question") } }
    }
}

// ---------------------------------------------------------------- Animateur : pilotage de la partie
@Composable
fun Host(game: HostGame, onExit: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    @Suppress("UNUSED_VARIABLE") val tick = game.changes.collectAsState().value   // force la recomposition
    var offline by remember { mutableStateOf(false) }
    var board by remember { mutableStateOf(false) }
    LocalView.current.keepScreenOn = true

    LaunchedEffect(Unit) {
        while (true) {
            runCatching { game.sync() }.onSuccess { offline = false }.onFailure { offline = true }
            delay(1500)
        }
    }
    fun send(c: String) { scope.launch { runCatching { game.command(c) }.onFailure { offline = true } } }

    val phase = game.phase
    val last = game.total - 1

    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(game.quiz.title, style = MaterialTheme.typography.headlineSmall)
        CodeTicket(game.code)
        YOutlinedButton(onClick = {
            val i = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "Rejoins mon quizz dans l'appli : code ${game.code}")
            }
            ctx.startActivity(Intent.createChooser(i, null))
        }) { Text("Partager le code") }
        if (offline) Text("⚠ Connexion perdue, nouvelle tentative…", color = MaterialTheme.colorScheme.error)
        Text("${game.players.size} joueur(s) connecté(s)")

        when (phase) {
            Phase.LOBBY -> YButton(onClick = { send("start") }) { Text("Démarrer le quizz") }
            Phase.QUESTION, Phase.CLOSED -> {
                val qu = game.quiz.questions[game.index]; val s = game.series
                Text("Question ${game.index + 1}/${last + 1} — partie $s — ${game.points} pts" + if (phase == Phase.CLOSED) " (clôturée)" else "")
                PopIn(game.index to s) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("À LIRE À VOIX HAUTE", style = MaterialTheme.typography.labelMedium, color = TigerOrange, fontWeight = FontWeight.Black)
                            Text("1re partie · ${qu.points1} pts", style = MaterialTheme.typography.labelMedium)
                            Text(qu.part1, style = MaterialTheme.typography.titleLarge)
                            if (qu.part2.isNotBlank()) {
                                Text(if (s == 2) "2nde partie · ${qu.points2} pts — donnée" else "2nde partie · ${qu.points2} pts — pas encore donnée",
                                    style = MaterialTheme.typography.labelMedium)
                                Text(qu.part2, style = MaterialTheme.typography.titleMedium,
                                    color = if (s == 2) TigerCream else TigerCream.copy(alpha = 0.55f))
                            }
                        }
                    }
                }
                Text("Réponse attendue : ${qu.accepted().joinToString(" / ")}", fontWeight = FontWeight.Bold)
                Text("Réponses reçues : ${game.answeredCount}/${game.players.size}")
                if (phase == Phase.QUESTION) {
                    YButton(enabled = s == 1 && qu.part2.isNotBlank(), onClick = { send("reveal") }) { Text("Afficher la seconde partie") }
                    YButton(onClick = { send("close") }) { Text("Clôturer et montrer la solution") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    YOutlinedButton(enabled = game.index > 0, onClick = { send("prev") }) { Text("← Précédente") }
                    YOutlinedButton(enabled = game.index < last, onClick = { send("next") }) { Text("Suivante →") }
                }
            }
            Phase.FINISHED -> { Text("Partie terminée", style = MaterialTheme.typography.titleLarge); BoardList(game.board()) }
        }

        if (phase != Phase.FINISHED) {
            YOutlinedButton(onClick = { board = true }) { Text("Tableau des scores (privé)") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = game.showScores, onCheckedChange = { send("scores") })
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Classement visible par les joueurs", fontWeight = FontWeight.Bold)
                    Text(if (game.showScores) "Activé : il s'affiche sur leurs écrans" else "Désactivé : vous seul le voyez", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (phase != Phase.LOBBY) YButton(onClick = { send("finish") }) { Text("Terminer la partie") }
        }
        YOutlinedButton(onClick = { scope.launch { runCatching { game.end() }; onExit() } }) { Text("Quitter (ferme la partie)") }
    }

    if (board) AlertDialog(onDismissRequest = { board = false }, title = { Text("Scores") },
        text = { BoardList(game.board()) }, confirmButton = { TextButton(onClick = { board = false }) { Text("Fermer") } })
}

// ---------------------------------------------------------------- Joueur
@Composable
fun PlayerScreen(prefs: SharedPreferences, onBack: () -> Unit) {
    var code by remember { mutableStateOf(prefs.getString("p_code", "") ?: "") }
    var token by remember { mutableStateOf(prefs.getString("p_token", "") ?: "") }
    var name by remember { mutableStateOf(prefs.getString("p_name", "") ?: "") }

    if (token.isBlank()) {
        PlayerJoin(code, name, onBack) { c, n, t ->
            prefs.edit().putString("p_code", c).putString("p_name", n).putString("p_token", t).apply()
            code = c; name = n; token = t
        }
    } else {
        PlayerGame(code, token, name, onBack) {
            prefs.edit().remove("p_code").remove("p_name").remove("p_token").apply()
            token = ""; onBack()
        }
    }
}

@Composable
fun PlayerJoin(code0: String, name0: String, onBack: () -> Unit, onJoined: (String, String, String) -> Unit) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf(code0) }
    var name by remember { mutableStateOf(name0) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text("← Accueil") }
        Text("Rejoindre une partie", style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(code, { code = it.uppercase().take(5) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Code de la partie") }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
        OutlinedTextField(name, { name = it.take(20) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Votre nom (unique)") })
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        YButton(enabled = !busy && code.length == 5 && name.isNotBlank(), onClick = {
            busy = true; error = ""
            scope.launch {
                runCatching { PlayerApi.join(code, name) }
                    .onSuccess { onJoined(code, name.trim(), it) }
                    .onFailure { error = it.message ?: "Erreur" }
                busy = false
            }
        }) { Text(if (busy) "Connexion…" else "Rejoindre") }
    }
}

@Composable
fun PlayerGame(code: String, token: String, name: String, onBack: () -> Unit, onLeave: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pub by remember { mutableStateOf<JSONObject?>(null) }
    var me by remember { mutableStateOf<JSONObject?>(null) }
    var gone by remember { mutableStateOf(false) }
    val mine = remember { mutableStateMapOf<String, String>() }    // "question_partie" -> ma réponse

    LaunchedEffect(token) {
        runCatching { (Db.get("games/$code/answers/$token") as? JSONObject)?.let { o -> o.keys().forEach { mine[it] = o.optString(it) } } }
        while (true) {
            runCatching {
                val p = Db.get("games/$code/pub") as? JSONObject
                if (p == null) gone = true
                else { gone = false; pub = p; me = Db.get("games/$code/scores/$token") as? JSONObject }
            }
            delay(2000)
        }
    }

    val p = pub
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("$name · Score : ${me?.optInt("s") ?: 0}", style = MaterialTheme.typography.titleMedium)
        when {
            gone -> Text("Cette partie n'existe plus (ou connexion perdue).")
            p == null -> Text("Connexion…")
            else -> when (p.getString("phase")) {
                "LOBBY" -> Text("C'est bientôt parti ! ${p.optInt("n")} joueur(s) connecté(s). En attente du début…")
                "QUESTION", "CLOSED" -> {
                    val closed = p.getString("phase") == "CLOSED"
                    val idx = p.getInt("index"); val series = p.getInt("series")
                    val key = "${idx}_$series"; val my = mine[key]
                    val answeredAny = mine.containsKey("${idx}_1") || mine.containsKey("${idx}_2")
                    val solved = me?.optBoolean("k") == true; val wrong = me?.optBoolean("w") == true
                    var input by remember(key) { mutableStateOf("") }
                    val canAnswer = !closed && my == null && !solved

                    PopIn(key) { Text("QUESTION ${idx + 1}", style = MaterialTheme.typography.displaySmall, color = TigerOrange) }
                    Text("sur ${p.getInt("total")} · ${p.getInt("points")} pts en jeu" +
                            if (series == 2) " · 💡 la seconde partie vient d'être donnée !" else "")
                    OutlinedTextField(my ?: input, { input = it.take(100) }, Modifier.fillMaxWidth(), singleLine = true,
                        enabled = canAnswer, label = { Text("Votre réponse") })
                    YButton(enabled = canAnswer && input.isNotBlank(), onClick = {
                        val t = input.trim(); mine[key] = t
                        scope.launch { runCatching { PlayerApi.answer(code, token, idx, series, t) }.onFailure { mine.remove(key) } }
                    }) { Text("Valider") }
                    val msg = when {
                        closed -> (if (solved) "🎉 Bonne réponse !" else if (answeredAny) "❌ Raté…" else "⏱️ Pas de réponse") +
                                "\nLa réponse était : ${p.optString("answer")}"
                        solved -> "🎉 Bonne réponse !"
                        wrong -> if (series == 1) "❌ Pas tout à fait… attendez la suite de la question." else "❌ Raté…"
                        my != null -> "⏳ Réponse envoyée, patientez…"
                        else -> ""
                    }
                    Banner(msg, if (solved) TigerGreen else if (wrong || closed) TigerRed else TigerYellow)
                }
                else -> Text("Partie terminée 🏁 — votre score final : ${me?.optInt("s") ?: 0} pts", style = MaterialTheme.typography.titleLarge)
            }
        }
        p?.optJSONArray("board")?.let { a ->
            Text("Classement", style = MaterialTheme.typography.titleMedium)
            BoardList(List(a.length()) { a.getJSONObject(it).let { o -> o.getString("name") to o.getInt("score") } })
        }
        YOutlinedButton(onClick = onLeave) { Text("Quitter la partie") }
    }
}
