package com.example.yooopquizz

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.util.UUID

/** Compare sans tenir compte de la casse, des accents, des espaces ni de la ponctuation ("À la Mer" = "alamer"). */
fun normalize(s: String): String =
    Normalizer.normalize(s.lowercase().replace("œ", "oe").replace("æ", "ae").replace("ß", "ss"), Normalizer.Form.NFD)
        .filter { it.isLetterOrDigit() }

/** Question en deux parties : la 2nde n'est affichée que si personne ne trouve avec la 1re (et rapporte moins de points). */
data class Question(
    val part1: String = "",
    val part2: String = "",
    val answers: String = "",       // réponses acceptées, séparées par « ; »
    val points1: Int = 10,
    val points2: Int = 5
) {
    fun accepted() = answers.split(";").map { it.trim() }.filter { it.isNotEmpty() }
    fun matches(input: String): Boolean {
        val n = normalize(input)
        return n.isNotEmpty() && accepted().any { normalize(it) == n }
    }
}

data class Quiz(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val questions: List<Question> = emptyList()
)

/** Un fichier JSON par quizz, dans le stockage privé de l'appli. */
class QuizStore(private val dir: File) {
    init { dir.mkdirs() }

    fun list(): List<Quiz> = dir.listFiles { f -> f.extension == "json" }.orEmpty()
        .mapNotNull { runCatching { quizOf(JSONObject(it.readText())) }.getOrNull() }   // ignore les anciens fichiers (format QCM)
        .sortedBy { it.title.lowercase() }

    fun save(q: Quiz) = File(dir, "${q.id}.json").writeText(json(q).toString(2))
    fun delete(id: String) { File(dir, "$id.json").delete() }

    private fun json(q: Quiz) = JSONObject().put("id", q.id).put("title", q.title)
        .put("questions", JSONArray(q.questions.map {
            JSONObject().put("part1", it.part1).put("part2", it.part2).put("answers", it.answers)
                .put("points1", it.points1).put("points2", it.points2)
        }))

    private fun quizOf(o: JSONObject) = Quiz(o.getString("id"), o.getString("title"),
        o.getJSONArray("questions").let { a ->
            List(a.length()) { i ->
                a.getJSONObject(i).let {
                    Question(it.getString("part1"), it.getString("part2"), it.getString("answers"), it.getInt("points1"), it.getInt("points2"))
                }
            }
        })
}
