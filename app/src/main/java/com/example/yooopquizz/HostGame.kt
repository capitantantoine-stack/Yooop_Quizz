package com.example.yooopquizz

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

enum class Phase { LOBBY, QUESTION, CLOSED, FINISHED }

/**
 * Le téléphone de l'animateur fait office de serveur : il tient l'état de la partie, calcule les scores,
 * et publie dans la base uniquement ce que les joueurs ont le droit de voir (la bonne réponse n'y apparaît
 * qu'à la clôture de la question).
 * Règles : une réponse tapée par partie de question ; bon avec la 1re partie = points1 ; faux puis bon avec la
 * 2nde partie = points2. Passer à la question suivante ne donne aucun point à ceux qui n'ont pas répondu.
 * Les réponses d'une partie sont figées dès qu'elle se termine (révélation, clôture, changement de question).
 */
class HostGame private constructor(val quiz: Quiz, val code: String) {
    val changes = MutableStateFlow(0)                        // pour rafraîchir l'UI Compose
    private val mutex = Mutex()

    @Volatile var phase = Phase.LOBBY; private set
    @Volatile var index = 0; private set
    @Volatile var showScores = false; private set
    @Volatile var players: Map<String, String> = emptyMap(); private set   // jeton -> nom

    private val answers = ConcurrentHashMap<Triple<String, Int, Int>, String>()   // (jeton, question, partie) -> texte tapé
    private val shown = ConcurrentHashMap<Int, Int>()                      // question -> série affichée
    private val locked = HashSet<Pair<Int, Int>>()                         // (question, série) figées
    private val closed = HashSet<Int>()
    private var lastPub = ""; private var lastScores = ""

    val total get() = quiz.questions.size
    val series: Int get() = shown[index] ?: 1
    val points: Int get() = quiz.questions[index].let { if (series == 1) it.points1 else it.points2 }
    val answeredCount get() = players.keys.count { answers.containsKey(Triple(it, index, series)) }
    fun inGame() = phase == Phase.QUESTION || phase == Phase.CLOSED

    /** Points gagnés sur la question q (null si le joueur n'a pas trouvé). */
    private fun solvedPoints(t: String, q: Int): Int? {
        val qu = quiz.questions[q]
        if (answers[Triple(t, q, 1)]?.let { qu.matches(it) } == true) return qu.points1
        if (answers[Triple(t, q, 2)]?.let { qu.matches(it) } == true) return qu.points2
        return null
    }
    private fun score(t: String) = quiz.questions.indices.sumOf { solvedPoints(t, it) ?: 0 }
    fun board(): List<Pair<String, Int>> = players.map { (t, n) -> n to score(t) }
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.lowercase() })

    // ---------- Synchronisation avec la base ----------
    /** Appelée régulièrement : récupère joueurs et réponses, recalcule, publie. */
    suspend fun sync() { mutex.withLock { pull(); publish(); changes.value++ } }

    private suspend fun pull() {
        (Db.get("games/$code/players") as? JSONObject)?.let { o ->
            players = o.keys().asSequence().associateWith { o.optJSONObject(it)?.optString("name") ?: "" }.filterValues { it.isNotBlank() }
        }
        if (phase == Phase.QUESTION && (index to series) !in locked) {
            val all = Db.get("games/$code/answers") as? JSONObject ?: return
            val key = "${index}_$series"
            for (t in players.keys) {
                val o = all.optJSONObject(t) ?: continue
                if (o.has(key)) answers.putIfAbsent(Triple(t, index, series), o.optString(key))
            }
        }
    }

    private suspend fun publish() {
        val pub = JSONObject().put("phase", phase.name).put("title", quiz.title).put("n", players.size).put("total", total)
        if (inGame()) {
            val qu = quiz.questions[index]
            pub.put("index", index).put("series", series).put("points", points)   // le texte de la question n'est jamais publié : l'animateur la lit à voix haute
            if (phase == Phase.CLOSED) pub.put("answer", qu.accepted().firstOrNull() ?: "")   // la réponse n'est publiée qu'à la clôture
        }
        if (showScores || phase == Phase.FINISHED)
            pub.put("board", JSONArray(board().map { JSONObject().put("name", it.first).put("score", it.second) }))
        val p = pub.toString()
        if (p != lastPub) { Db.put("games/$code/pub", p); lastPub = p }

        val sc = JSONObject()
        for (t in players.keys) {
            val ok = inGame() && solvedPoints(t, index) != null                                     // a trouvé cette question
            val ko = inGame() && !ok && answers.containsKey(Triple(t, index, series))               // a répondu faux à cette partie
            sc.put(t, JSONObject().put("s", score(t)).put("k", ok).put("w", ko))
        }
        val s = sc.toString()
        if (s != lastScores) { Db.put("games/$code/scores", s); lastScores = s }
    }

    // ---------- Commandes de l'animateur ----------
    suspend fun command(c: String) {
        mutex.withLock {
            pull()                                            // dernière récupération des réponses avant de figer
            val last = total - 1
            fun lockOpen() { if (phase == Phase.QUESTION) locked.add(index to series) }
            fun go(i: Int) { closed.add(index); index = i; phase = if (i in closed) Phase.CLOSED else Phase.QUESTION }
            when (c) {
                "start" -> if (phase == Phase.LOBBY && total > 0) { index = 0; phase = Phase.QUESTION }
                "reveal" -> if (phase == Phase.QUESTION && series == 1 && quiz.questions[index].part2.isNotBlank()) { lockOpen(); shown[index] = 2 }
                "close" -> if (phase == Phase.QUESTION) { lockOpen(); closed.add(index); phase = Phase.CLOSED }
                "next" -> if (inGame() && index < last) { lockOpen(); go(index + 1) }
                "prev" -> if (inGame() && index > 0) { lockOpen(); go(index - 1) }
                "scores" -> showScores = !showScores
                "finish" -> { lockOpen(); phase = Phase.FINISHED }
            }
            publish(); changes.value++
        }
    }

    /** Ferme la partie : supprime toutes ses données de la base. */
    suspend fun end() { Db.delete("games/$code") }

    companion object {
        private const val ALPHA = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

        suspend fun create(quiz: Quiz): HostGame {
            repeat(10) {
                val g = HostGame(quiz, (1..5).map { ALPHA.random() }.joinToString(""))
                val pub = JSONObject().put("phase", "LOBBY").put("title", quiz.title).put("n", 0).put("total", quiz.questions.size).toString()
                if (Db.put("games/${g.code}/pub", pub, onlyIfAbsent = true)) { g.lastPub = pub; return g }
            }
            throw Exception("Impossible de créer la partie, réessayez.")
        }
    }
}

object Session {
    var game: HostGame? = null
    fun stop() { game = null }
}
